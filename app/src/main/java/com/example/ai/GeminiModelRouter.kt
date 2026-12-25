package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.local.PreferencesStore
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

private const val TAG = "GeminiModelRouter"

enum class ModelHealthStatus {
    ACTIVE,     // Pinned sticky working model
    READY,      // Healthy and available
    COOLDOWN,   // Temporarily benched due to 429/503/timeout
    ERROR,      // Last call failed with non-transient error
    DISABLED    // Turned off by user
}

data class GeminiModelSpec(
    val id: String,
    val displayName: String,
    val roleLabel: String,
    val thinkingLevel: ThinkingLevel,
    val timeoutMs: Long
)

data class ModelHealthEntry(
    val spec: GeminiModelSpec,
    val isEnabled: Boolean = true,
    val isPinnedActive: Boolean = false,
    val status: ModelHealthStatus = ModelHealthStatus.READY,
    val cooldownUntilMs: Long = 0L,
    val consecutiveFailures: Int = 0,
    val lastLatencyMs: Long = 0L,
    val lastErrorSummary: String = ""
) {
    fun cooldownSecondsRemaining(nowMs: Long = System.currentTimeMillis()): Int {
        if (cooldownUntilMs <= nowMs) return 0
        return ((cooldownUntilMs - nowMs + 999L) / 1000L).toInt()
    }
}

data class RouterState(
    val models: List<ModelHealthEntry> = emptyList(),
    val activeModelId: String = "gemini-4-hydrogen",
    val activeSwitchBanner: String? = null,
    val isRouting: Boolean = false,
    val totalFailovers: Int = 0,
    val isTestingModels: Boolean = false,
    val nowMs: Long = System.currentTimeMillis()
)

data class RoutedResult<T>(
    val value: T,
    val modelId: String,
    val latencyMs: Long,
    val failoversUsed: Int
)

/**
 * Multi-model Gemini router engineered for free-tier quota resilience:
 * - Tries supported billing-free models sequentially (total timeout <= 60s)
 * - Pins the first working model (Sticky Active Model) in DataStore
 * - Applies escalating circuit-breaker cooldowns (60s -> 120s -> 300s) on 429/503/504/timeout
 * - Surfaces real errors cleanly without falling back on 400/403/App Check failures
 */
class GeminiModelRouter(
    private val preferencesStore: PreferencesStore
) {
    companion object {
        val SUPPORTED_SPECS: List<GeminiModelSpec> = listOf(
            GeminiModelSpec(
                id = "gemini-4-hydrogen",
                displayName = "Gemini 4 Hydrogen",
                roleLabel = "Ana Çok Modlu (LOW)",
                thinkingLevel = ThinkingLevel.LOW,
                timeoutMs = 18_000L
            ),
            GeminiModelSpec(
                id = "gemini-3.8-flash",
                displayName = "Gemini 3.8 Flash",
                roleLabel = "Yedek Genel (LOW)",
                thinkingLevel = ThinkingLevel.LOW,
                timeoutMs = 18_000L
            ),
            GeminiModelSpec(
                id = "gemini-3.5-flash-lite",
                displayName = "Gemini 3.5 Flash-Lite",
                roleLabel = "Ultra Hızlı (MINIMAL)",
                thinkingLevel = ThinkingLevel.MINIMAL,
                timeoutMs = 24_000L
            )
        )

        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_PHRASES = listOf(
            "unavailable", "overloaded", "high demand", "resource exhausted",
            "resource_exhausted", "quota", "rate limit", "too many requests",
            "deadline exceeded"
        )
        private val COOLDOWN_STEPS_MS = longArrayOf(60_000L, 120_000L, 300_000L)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val structuredModelCache = mutableMapOf<String, GenerativeModel>()
    private val pingModelCache = mutableMapOf<String, GenerativeModel>()

    private val _state = MutableStateFlow(
        RouterState(
            models = SUPPORTED_SPECS.mapIndexed { idx, spec ->
                ModelHealthEntry(
                    spec = spec,
                    isPinnedActive = idx == 0,
                    status = if (idx == 0) ModelHealthStatus.ACTIVE else ModelHealthStatus.READY
                )
            }
        )
    )
    val state: StateFlow<RouterState> = _state.asStateFlow()

    init {
        scope.launch {
            val saved = preferencesStore.settingsFlow.first()
            applySavedPreferences(
                stickyId = saved.stickyModelId,
                orderCsv = saved.modelOrderCsv,
                disabledCsv = saved.disabledModelsCsv
            )
            // Tick every second so cooldown countdown badges stay live in UI
            while (true) {
                delay(1000L)
                val now = System.currentTimeMillis()
                _state.update { current ->
                    val updated = current.models.map { entry ->
                        if (entry.status == ModelHealthStatus.COOLDOWN && entry.cooldownUntilMs <= now) {
                            entry.copy(
                                status = if (entry.isPinnedActive && entry.isEnabled) {
                                    ModelHealthStatus.ACTIVE
                                } else if (entry.isEnabled) {
                                    ModelHealthStatus.READY
                                } else {
                                    ModelHealthStatus.DISABLED
                                },
                                cooldownUntilMs = 0L
                            )
                        } else {
                            entry
                        }
                    }
                    current.copy(models = updated, nowMs = now)
                }
            }
        }
    }

    private fun applySavedPreferences(stickyId: String, orderCsv: String, disabledCsv: String) {
        val orderedIds = orderCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val disabledSet = disabledCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val orderedSpecs = buildList {
            orderedIds.forEach { id ->
                SUPPORTED_SPECS.firstOrNull { it.id == id }?.let { if (!contains(it)) add(it) }
            }
            SUPPORTED_SPECS.forEach { if (!contains(it)) add(it) }
        }
        val effectiveSticky = orderedSpecs.firstOrNull {
            it.id == stickyId && it.id !in disabledSet
        }?.id ?: orderedSpecs.firstOrNull { it.id !in disabledSet }?.id ?: orderedSpecs.first().id

        _state.update { current ->
            current.copy(
                activeModelId = effectiveSticky,
                models = orderedSpecs.map { spec ->
                    val enabled = spec.id !in disabledSet
                    val pinned = spec.id == effectiveSticky && enabled
                    ModelHealthEntry(
                        spec = spec,
                        isEnabled = enabled,
                        isPinnedActive = pinned,
                        status = when {
                            !enabled -> ModelHealthStatus.DISABLED
                            pinned -> ModelHealthStatus.ACTIVE
                            else -> ModelHealthStatus.READY
                        }
                    )
                }
            )
        }
    }

    private fun getStructuredModel(spec: GeminiModelSpec): GenerativeModel {
        return structuredModelCache.getOrPut(spec.id) {
            Firebase.ai.generativeModel(
                modelName = spec.id,
                systemInstruction = content { text(AiWizardSchema.systemInstructionText) },
                generationConfig = generationConfig {
                    responseMimeType = "application/json"
                    responseSchema = AiWizardSchema.responseSchema
                    maxOutputTokens = 4096
                    thinkingConfig = thinkingConfig {
                        thinkingLevel = spec.thinkingLevel
                    }
                }
            )
        }
    }

    private fun getPingModel(spec: GeminiModelSpec): GenerativeModel {
        return pingModelCache.getOrPut(spec.id) {
            Firebase.ai.generativeModel(
                modelName = spec.id,
                generationConfig = generationConfig {
                    maxOutputTokens = 64
                    thinkingConfig = thinkingConfig {
                        thinkingLevel = spec.thinkingLevel
                    }
                }
            )
        }
    }

    private fun buildCandidateQueue(): List<ModelHealthEntry> {
        val now = System.currentTimeMillis()
        val enabled = _state.value.models.filter { it.isEnabled }
        if (enabled.isEmpty()) return emptyList()

        // 1. Pinned sticky model if NOT currently in cooldown
        val stickyReady = enabled.filter {
            it.isPinnedActive && it.cooldownUntilMs <= now
        }
        // 2. Other healthy models in user priority order
        val otherReady = enabled.filter {
            !it.isPinnedActive && it.cooldownUntilMs <= now
        }
        // 3. Cooldown models sorted by earliest expiry (last-resort if all are in cooldown)
        val cooledDown = enabled.filter { it.cooldownUntilMs > now }
            .sortedBy { it.cooldownUntilMs }

        return stickyReady + otherReady + cooledDown
    }

    suspend fun runWizardTurn(
        promptParts: Content,
        onStatus: (String) -> Unit
    ): RoutedResult<AiWizardResponse> {
        val candidates = buildCandidateQueue()
        if (candidates.isEmpty()) {
            throw IllegalStateException("Tüm Gemini modelleri devre dışı. Sistem > AI Modelleri panelinden en az bir model açın.")
        }

        _state.update { it.copy(isRouting = true, activeSwitchBanner = null) }
        var failovers = 0
        var lastTransientError: Exception? = null

        try {
            for ((index, candidate) in candidates.withIndex()) {
                val spec = candidate.spec
                onStatus("${spec.displayName} ile analiz ediliyor...")
                val startMs = System.currentTimeMillis()

                try {
                    val jsonString = withTimeout(spec.timeoutMs) {
                        val model = getStructuredModel(spec)
                        val buffer = StringBuilder()
                        model.generateContentStream(promptParts).collect { chunk ->
                            val delta = chunk.text
                            if (!delta.isNullOrEmpty()) {
                                buffer.append(delta)
                            }
                        }
                        buffer.toString()
                    }
                    if (jsonString.isBlank()) {
                        throw IllegalStateException("${spec.displayName} boş yanıt döndürdü.")
                    }
                    val parsed = AiWizardSchema.parseResponse(jsonString)
                    val latency = System.currentTimeMillis() - startMs
                    markSuccess(spec.id, latency, failovers)
                    return RoutedResult(parsed, spec.id, latency, failovers)
                } catch (e: TimeoutCancellationException) {
                    currentCoroutineContext().ensureActive()
                    lastTransientError = e
                    markCooldown(spec.id, "Zaman aşımı (${spec.timeoutMs / 1000}sn)")
                    Log.w(TAG, "${spec.id} timed out; rotating to next model", e)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (!isTransientAiFailure(e)) {
                        markHardError(spec.id, e.localizedMessage ?: "Yetkilendirme/istek hatası")
                        throw e
                    }
                    lastTransientError = e
                    val reason = friendlyTransientReason(e)
                    markCooldown(spec.id, reason)
                    Log.w(TAG, "${spec.id} hit transient error ($reason); rotating", e)
                }

                // Prepare banner for next candidate if available
                if (index + 1 < candidates.size) {
                    failovers++
                    val nextSpec = candidates[index + 1].spec
                    val banner = "${spec.displayName} meşgul/kota dolu -> ${nextSpec.displayName} deneniyor..."
                    _state.update { it.copy(activeSwitchBanner = banner) }
                    onStatus(banner)
                }
            }

            throw lastTransientError
                ?: IllegalStateException("Tüm Gemini modellerinde kota dolu veya geçici erişim hatası oluştu.")
        } finally {
            _state.update { it.copy(isRouting = false) }
        }
    }

    fun pingAllModels() {
        if (_state.value.isTestingModels) return
        scope.launch {
            _state.update { it.copy(isTestingModels = true, activeSwitchBanner = "Modeller test ediliyor...") }
            var firstWorking: String? = null
            try {
                for (entry in _state.value.models.filter { it.isEnabled }) {
                    val spec = entry.spec
                    val startMs = System.currentTimeMillis()
                    try {
                        val reply = withTimeout(15_000L) {
                            val buf = StringBuilder()
                            getPingModel(spec).generateContentStream("Sadece OK yaz.").collect { chunk ->
                                buf.append(chunk.text.orEmpty())
                            }
                            buf.toString()
                        }
                        val latency = System.currentTimeMillis() - startMs
                        if (reply.isNotBlank()) {
                            markSuccess(spec.id, latency, 0, pin = firstWorking == null)
                            if (firstWorking == null) firstWorking = spec.id
                        }
                    } catch (e: TimeoutCancellationException) {
                        currentCoroutineContext().ensureActive()
                        markCooldown(spec.id, "Test zaman aşımı")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (isTransientAiFailure(e)) {
                            markCooldown(spec.id, friendlyTransientReason(e))
                        } else {
                            markHardError(spec.id, e.localizedMessage ?: "Hata")
                        }
                    }
                }
                _state.update {
                    it.copy(
                        activeSwitchBanner = if (firstWorking != null) {
                            "Test tamamlandı. Çalışan sabit model: $firstWorking"
                        } else {
                            "Hiçbir model yanıt vermedi. Bağlantı/App Check durumunu kontrol edin."
                        }
                    )
                }
            } finally {
                _state.update { it.copy(isTestingModels = false) }
            }
        }
    }

    fun pinModel(modelId: String) {
        scope.launch {
            preferencesStore.setStickyModel(modelId)
            _state.update { current ->
                current.copy(
                    activeModelId = modelId,
                    activeSwitchBanner = "Sabit model değiştirildi: $modelId",
                    models = current.models.map { entry ->
                        val isTarget = entry.spec.id == modelId
                        entry.copy(
                            isPinnedActive = isTarget && entry.isEnabled,
                            status = when {
                                !entry.isEnabled -> ModelHealthStatus.DISABLED
                                entry.cooldownUntilMs > System.currentTimeMillis() -> ModelHealthStatus.COOLDOWN
                                isTarget -> ModelHealthStatus.ACTIVE
                                else -> ModelHealthStatus.READY
                            }
                        )
                    }
                )
            }
        }
    }

    fun toggleModelEnabled(modelId: String) {
        scope.launch {
            val currentList = _state.value.models
            val target = currentList.firstOrNull { it.spec.id == modelId } ?: return@launch
            val enabledCount = currentList.count { it.isEnabled }
            if (target.isEnabled && enabledCount <= 1) return@launch // Keep at least one enabled

            val updated = currentList.map { entry ->
                if (entry.spec.id == modelId) {
                    val nextEnabled = !entry.isEnabled
                    entry.copy(
                        isEnabled = nextEnabled,
                        isPinnedActive = if (!nextEnabled) false else entry.isPinnedActive,
                        status = if (nextEnabled) ModelHealthStatus.READY else ModelHealthStatus.DISABLED
                    )
                } else entry
            }
            val disabledCsv = updated.filter { !it.isEnabled }.joinToString(",") { it.spec.id }
            preferencesStore.setDisabledModels(disabledCsv)
            val nextActive = updated.firstOrNull { it.isPinnedActive && it.isEnabled }?.spec?.id
                ?: updated.firstOrNull { it.isEnabled }?.spec?.id
                ?: updated.first().spec.id
            preferencesStore.setStickyModel(nextActive)
            _state.update {
                it.copy(
                    activeModelId = nextActive,
                    models = updated.map { e ->
                        val pin = e.spec.id == nextActive && e.isEnabled
                        e.copy(
                            isPinnedActive = pin,
                            status = when {
                                !e.isEnabled -> ModelHealthStatus.DISABLED
                                e.cooldownUntilMs > System.currentTimeMillis() -> ModelHealthStatus.COOLDOWN
                                pin -> ModelHealthStatus.ACTIVE
                                else -> ModelHealthStatus.READY
                            }
                        )
                    }
                )
            }
        }
    }

    fun moveModelPriority(modelId: String, direction: Int) {
        scope.launch {
            val list = _state.value.models.toMutableList()
            val idx = list.indexOfFirst { it.spec.id == modelId }
            if (idx == -1) return@launch
            val newIdx = (idx + direction).coerceIn(0, list.lastIndex)
            if (idx == newIdx) return@launch
            val item = list.removeAt(idx)
            list.add(newIdx, item)
            preferencesStore.setModelOrder(list.joinToString(",") { it.spec.id })
            _state.update { it.copy(models = list) }
        }
    }

    fun resetCooldowns() {
        _state.update { current ->
            current.copy(
                activeSwitchBanner = "Tüm soğuma süreleri sıfırlandı.",
                models = current.models.map { entry ->
                    entry.copy(
                        cooldownUntilMs = 0L,
                        consecutiveFailures = 0,
                        lastErrorSummary = "",
                        status = when {
                            !entry.isEnabled -> ModelHealthStatus.DISABLED
                            entry.isPinnedActive -> ModelHealthStatus.ACTIVE
                            else -> ModelHealthStatus.READY
                        }
                    )
                }
            )
        }
    }

    private fun markSuccess(modelId: String, latencyMs: Long, failoversUsed: Int, pin: Boolean = true) {
        if (pin) {
            scope.launch { preferencesStore.setStickyModel(modelId) }
        }
        _state.update { current ->
            val targetPin = if (pin) modelId else current.activeModelId
            current.copy(
                activeModelId = targetPin,
                totalFailovers = current.totalFailovers + failoversUsed,
                activeSwitchBanner = if (failoversUsed > 0) {
                    "Geçiş başarılı: $modelId sabitlendi (${latencyMs}ms)"
                } else {
                    current.activeSwitchBanner
                },
                models = current.models.map { entry ->
                    if (entry.spec.id == modelId) {
                        entry.copy(
                            isPinnedActive = entry.spec.id == targetPin && entry.isEnabled,
                            status = if (entry.spec.id == targetPin) ModelHealthStatus.ACTIVE else ModelHealthStatus.READY,
                            cooldownUntilMs = 0L,
                            consecutiveFailures = 0,
                            lastLatencyMs = latencyMs,
                            lastErrorSummary = ""
                        )
                    } else if (pin) {
                        entry.copy(
                            isPinnedActive = false,
                            status = when {
                                !entry.isEnabled -> ModelHealthStatus.DISABLED
                                entry.cooldownUntilMs > System.currentTimeMillis() -> ModelHealthStatus.COOLDOWN
                                else -> ModelHealthStatus.READY
                            }
                        )
                    } else {
                        entry
                    }
                }
            )
        }
    }

    private fun markCooldown(modelId: String, reason: String) {
        val now = System.currentTimeMillis()
        _state.update { current ->
            current.copy(
                models = current.models.map { entry ->
                    if (entry.spec.id == modelId) {
                        val failures = entry.consecutiveFailures + 1
                        val stepIdx = (failures - 1).coerceIn(0, COOLDOWN_STEPS_MS.lastIndex)
                        entry.copy(
                            status = ModelHealthStatus.COOLDOWN,
                            cooldownUntilMs = now + COOLDOWN_STEPS_MS[stepIdx],
                            consecutiveFailures = failures,
                            lastErrorSummary = reason
                        )
                    } else {
                        entry
                    }
                }
            )
        }
    }

    private fun markHardError(modelId: String, message: String) {
        _state.update { current ->
            current.copy(
                models = current.models.map { entry ->
                    if (entry.spec.id == modelId) {
                        entry.copy(
                            status = ModelHealthStatus.ERROR,
                            lastErrorSummary = message.take(120)
                        )
                    } else {
                        entry
                    }
                }
            )
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private fun friendlyTransientReason(e: Exception): String {
        val msg = e.message.orEmpty().lowercase()
        return when {
            e is QuotaExceededException || "429" in msg || "quota" in msg || "rate limit" in msg -> "Kota dolu (429)"
            "503" in msg || "overloaded" in msg || "high demand" in msg || "unavailable" in msg -> "Sunucu yoğun (503)"
            e is RequestTimeoutException || "504" in msg || "deadline" in msg -> "Zaman aşımı"
            else -> "Geçici yoğunluk"
        }
    }

    fun downscaleForAi(bitmap: Bitmap, maxDim: Int = 1280): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val longest = maxOf(w, h)
        if (longest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / longest.toFloat()
        return Bitmap.createScaledBitmap(
            bitmap,
            (w * ratio).toInt().coerceAtLeast(1),
            (h * ratio).toInt().coerceAtLeast(1),
            true
        )
    }
}
