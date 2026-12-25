package com.example.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiGeneratedPlan
import com.example.ai.AiWizardSchema
import com.example.ai.GeminiModelRouter
import com.example.ai.RouterState
import com.example.data.local.AiSessionMessageEntity
import com.example.data.local.AppSettings
import com.example.data.local.ExecutionLogEntity
import com.example.data.local.MacroDatabase
import com.example.data.local.MacroEntity
import com.example.data.local.MacroKvEntryEntity
import com.example.data.local.MacroRepository
import com.example.data.local.PreferencesStore
import com.example.data.local.ScheduleRuleEntity
import com.example.data.local.VisualTemplateEntity
import com.example.domain.BlockType
import com.example.domain.MacroBackupCodec
import com.example.domain.MacroBlock
import com.example.domain.MacroBlockCompiler
import com.example.engine.ActionRecorder
import com.example.engine.LuaSandboxEngine
import com.example.engine.OcrHit
import com.example.engine.PixelSample
import com.example.engine.PolicyViolation
import com.example.engine.ScriptPolicyGuard
import com.example.engine.TemplateMatchResult
import com.example.engine.VisionEngine
import com.example.service.FloatingOverlayService
import com.example.service.MacroAccessibilityService
import com.example.service.MacroForegroundService
import com.example.service.RuntimeBus
import com.example.service.RuntimeSnapshot
import com.example.service.ScreenCaptureManager
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

private const val TAG = "MacroHarlerVM"

sealed interface AiUiState {
    data object Idle : AiUiState
    data class Loading(val statusText: String) : AiUiState
    data class Error(val message: String) : AiUiState
}

data class VisionLabState(
    val sourceBitmap: Bitmap? = null,
    val sourceLabel: String = "Henüz test karesi seçilmedi",
    val sampledPixel: PixelSample? = null,
    val ocrFullText: String = "",
    val ocrHits: List<OcrHit> = emptyList(),
    val ocrKeyword: String = "Buz Metin",
    val lastMatchResult: TemplateMatchResult? = null,
    val selectedTemplateId: String? = null,
    val barPercentSample: Double? = null,
    val isBusy: Boolean = false,
    val statusMessage: String? = null
)

class MacroHarlerViewModel(application: Application) : AndroidViewModel(application) {

    private val dao = MacroDatabase.getInstance(application).macroDao()
    val repository = MacroRepository(dao)
    val preferencesStore = PreferencesStore(application)
    val luaEngine = LuaSandboxEngine(application, repository)
    val modelRouter = GeminiModelRouter(preferencesStore)
    val actionRecorder = ActionRecorder()

    val macros: StateFlow<List<MacroEntity>> = repository.macros
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val templates: StateFlow<List<VisualTemplateEntity>> = repository.templates
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val schedules: StateFlow<List<ScheduleRuleEntity>> = repository.schedules
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val logs: StateFlow<List<ExecutionLogEntity>> = repository.recentLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val allKv: StateFlow<List<MacroKvEntryEntity>> = repository.allKv
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val aiMessages: StateFlow<List<AiSessionMessageEntity>> = repository.observeAiMessages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val settings: StateFlow<AppSettings> = preferencesStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val runtimeState: StateFlow<RuntimeSnapshot> = RuntimeBus.state
    val routerState: StateFlow<RouterState> = modelRouter.state

    private val _selectedMacroId = MutableStateFlow<String?>(null)
    val selectedMacroId: StateFlow<String?> = _selectedMacroId.asStateFlow()

    private val _aiUiState = MutableStateFlow<AiUiState>(AiUiState.Idle)
    val aiUiState: StateFlow<AiUiState> = _aiUiState.asStateFlow()

    private val _pendingAiImageUri = MutableStateFlow<Uri?>(null)
    val pendingAiImageUri: StateFlow<Uri?> = _pendingAiImageUri.asStateFlow()

    private val _pendingAiImageTag = MutableStateFlow<String?>(null)
    val pendingAiImageTag: StateFlow<String?> = _pendingAiImageTag.asStateFlow()

    private val _visionState = MutableStateFlow(VisionLabState())
    val visionState: StateFlow<VisionLabState> = _visionState.asStateFlow()

    private val _studioViolations = MutableStateFlow<List<PolicyViolation>>(emptyList())
    val studioViolations: StateFlow<List<PolicyViolation>> = _studioViolations.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _ssrfTestOutput = MutableStateFlow<String?>(null)
    val ssrfTestOutput: StateFlow<String?> = _ssrfTestOutput.asStateFlow()

    init {
        viewModelScope.launch {
            repository.seedStarterTemplatesIfEmpty()
            repository.ensureMasterPresetExists()
            refreshSystemServiceStatus()
            val msgs = repository.getAiMessages()
            if (msgs.isEmpty()) {
                repository.insertAiMessage(
                    AiSessionMessageEntity(
                        role = "MODEL",
                        text = "Merhaba! Ben Macro Harler AI sihirbazıyım. Etkinlik saatlerini, HP iksir kuralını ve kesmek istediğin hedefleri (ör. 'Saat 20:00'de gir, Buz Metin ve Kamış Metni kes, uzaktakilere tıkla, HP %45 altında iksir bas') yazabilir veya ekran görüntüsü ekleyebilirsin. Eksik olan fotoğrafları senden tek tek isteyip tam otomasyonu hazırlayacağım.",
                        modelUsed = "hazır"
                    )
                )
            }
        }
        wireServiceCallbacks()
    }

    private fun wireServiceCallbacks() {
        MacroForegroundService.onScheduleTriggered = { macroId, eventName, targetsCsv ->
            viewModelScope.launch {
                val macro = repository.getMacroById(macroId) ?: return@launch
                val bundle = Bundle().apply {
                    putString("event_name", eventName)
                    putString("targets", targetsCsv)
                }
                luaEngine.startMacro(macro, bundle)
            }
        }
        FloatingOverlayService.onOverlayRunClicked = {
            viewModelScope.launch {
                val targetId = _selectedMacroId.value
                val macro = (if (targetId != null) repository.getMacroById(targetId) else null)
                    ?: macros.value.firstOrNull()
                if (macro != null) {
                    runMacro(macro)
                } else {
                    _toastMessage.value = "Çalıştırılacak makro bulunamadı"
                }
            }
        }
        FloatingOverlayService.onOverlayPauseToggle = { pause ->
            luaEngine.setPaused(pause)
        }
        FloatingOverlayService.onOverlayStopClicked = {
            stopMacro()
        }
        FloatingOverlayService.onOverlayQuickOcr = {
            viewModelScope.launch {
                val frame = ScreenCaptureManager.getCurrentFrame()
                if (frame == null) {
                    MacroForegroundService.postAlertNotification(
                        getApplication(),
                        "OCR Uyarısı",
                        "Önce Ekran Yakalama (MediaProjection) başlatın."
                    )
                    return@launch
                }
                val (txt, hits) = withContext(Dispatchers.IO) { VisionEngine.recognizeText(frame) }
                RuntimeBus.update { it.copy(lastOcrPreview = txt.take(90).ifBlank { "Metin yok" }) }
                repository.log("OVERLAY", "OCR", "Hızlı OCR (${hits.size} satır): ${txt.replace('\n', ' ').take(90)}")
                MacroForegroundService.postAlertNotification(
                    getApplication(),
                    "OCR Sonucu (${hits.size} satır)",
                    txt.replace('\n', ' ').take(100).ifBlank { "Metin bulunamadı" }
                )
            }
        }
        FloatingOverlayService.onOverlayStartRecording = {
            actionRecorder.start()
            RuntimeBus.update { it.copy(isRecording = true, recordedStepCount = 0) }
        }
        FloatingOverlayService.onOverlayRecordTap = { x, y ->
            val count = actionRecorder.recordTap(x, y)
            RuntimeBus.update { it.copy(recordedStepCount = count) }
        }
        FloatingOverlayService.onOverlayStopRecording = {
            viewModelScope.launch {
                val newBlocks = actionRecorder.stopAndBuildBlocks()
                RuntimeBus.update { it.copy(isRecording = false, recordedStepCount = 0) }
                if (newBlocks.isEmpty()) return@launch
                val targetId = _selectedMacroId.value
                val macro = (if (targetId != null) repository.getMacroById(targetId) else null)
                    ?: macros.value.firstOrNull()
                if (macro != null) {
                    val merged = MacroBlockCompiler.fromJson(macro.blocksJson) + newBlocks
                    val updated = macro.copy(
                        blocksJson = MacroBlockCompiler.toJson(merged),
                        luaCode = MacroBlockCompiler.compileToLua(macro.name, merged),
                        updatedAt = System.currentTimeMillis()
                    )
                    repository.upsertMacro(updated)
                    repository.log(macro.id, "INFO", "Kayıt tamamlandı: ${newBlocks.size} adım eklendi.")
                    _toastMessage.value = "Kayıt '${macro.name}' makrosuna eklendi (${newBlocks.size} adım)"
                } else {
                    val id = "rec_${UUID.randomUUID().toString().take(8)}"
                    repository.upsertMacro(
                        MacroEntity(
                            id = id,
                            name = "Kayıtlı Makro",
                            description = "Kayan kayıtçı ile kaydedildi",
                            category = "ROTATION",
                            sourceType = "RECORDED",
                            blocksJson = MacroBlockCompiler.toJson(newBlocks),
                            luaCode = MacroBlockCompiler.compileToLua("Kayıtlı Makro", newBlocks)
                        )
                    )
                    _selectedMacroId.value = id
                }
            }
        }
    }

    fun clearToast() { _toastMessage.value = null }
    fun showToast(msg: String) { _toastMessage.value = msg }

    fun refreshSystemServiceStatus() {
        val enabled = MacroAccessibilityService.isEnabledInSystemSettings(getApplication())
        RuntimeBus.update { it.copy(accessibilityConnected = enabled) }
        RuntimeBus.refreshMemory()
    }

    fun selectMacro(macroId: String) {
        _selectedMacroId.value = macroId
        viewModelScope.launch {
            repository.getMacroById(macroId)?.let {
                _studioViolations.value = ScriptPolicyGuard.scanScript(it.luaCode)
            }
        }
    }

    fun scanLua(code: String) { _studioViolations.value = ScriptPolicyGuard.scanScript(code) }

    fun createNewMacro(name: String, description: String) {
        viewModelScope.launch {
            val id = "macro_${UUID.randomUUID().toString().take(8)}"
            val starterBlocks = listOf(
                MacroBlock(type = BlockType.OCR_FIND, title = "Uzak Hedef Ara", param1 = "Buz Metin"),
                MacroBlock(type = BlockType.ASYNC_WAIT, title = "Bekle", param1 = "750")
            )
            val entity = MacroEntity(
                id = id,
                name = name.ifBlank { "Yeni Makro" },
                description = description.ifBlank { "Özel Metin2 makro betiği" },
                category = "AI_CUSTOM",
                sourceType = "USER",
                blocksJson = MacroBlockCompiler.toJson(starterBlocks),
                luaCode = MacroBlockCompiler.compileToLua(name.ifBlank { "Yeni Makro" }, starterBlocks),
                maxCps = settings.value.globalMaxCps
            )
            repository.upsertMacro(entity)
            _selectedMacroId.value = id
            _toastMessage.value = "Makro oluşturuldu: ${entity.name}"
        }
    }

    fun cloneMacro(macro: MacroEntity) {
        viewModelScope.launch {
            val id = "copy_${UUID.randomUUID().toString().take(8)}"
            repository.upsertMacro(
                macro.copy(
                    id = id,
                    name = "${macro.name} (Kopya)",
                    sourceType = "USER",
                    lastStatus = "HAZIR",
                    createdAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis()
                )
            )
            _toastMessage.value = "Makro kopyalandı"
        }
    }

    fun exportMacroJson(macro: MacroEntity): String = MacroBackupCodec.exportMacroJson(macro)

    fun importMacroJson(rawJson: String) {
        viewModelScope.launch {
            val parsed = MacroBackupCodec.importMacroJson(rawJson)
            parsed.onSuccess { entity ->
                repository.upsertMacro(entity)
                _selectedMacroId.value = entity.id
                _toastMessage.value = "İçe aktarıldı: ${entity.name}"
            }.onFailure { err ->
                _toastMessage.value = "Geçersiz JSON: ${err.localizedMessage}"
            }
        }
    }

    fun saveMacro(macro: MacroEntity) {
        viewModelScope.launch {
            val violations = ScriptPolicyGuard.scanScript(macro.luaCode)
            _studioViolations.value = violations
            repository.upsertMacro(macro.copy(updatedAt = System.currentTimeMillis()))
            _toastMessage.value = if (violations.isEmpty()) "Kaydedildi (ScriptPolicyGuard temiz)"
            else "Kaydedildi — ${violations.size} politika uyarısı var"
        }
    }

    fun deleteMacro(id: String) {
        viewModelScope.launch {
            if (runtimeState.value.activeMacroId == id) luaEngine.stopActiveMacro()
            repository.deleteMacro(id)
            if (_selectedMacroId.value == id) _selectedMacroId.value = null
            _toastMessage.value = "Makro ve izole KV verileri silindi"
        }
    }

    fun runMacro(macro: MacroEntity) {
        if (!runtimeState.value.foregroundServiceRunning) {
            MacroForegroundService.start(getApplication(), "Çalışıyor: ${macro.name}")
        }
        luaEngine.startMacro(macro.copy(maxCps = settings.value.globalMaxCps))
    }

    fun togglePauseMacro() { luaEngine.setPaused(!runtimeState.value.isPaused) }
    fun stopMacro() { luaEngine.stopActiveMacro() }

    fun startForegroundService() {
        MacroForegroundService.start(getApplication())
        _toastMessage.value = "Ön plan servisi başlatıldı"
    }

    fun stopForegroundService() {
        luaEngine.stopActiveMacro()
        MacroForegroundService.stop(getApplication())
        _toastMessage.value = "Ön plan servisi durduruldu"
    }

    fun startFloatingOverlay(): Boolean {
        val ok = FloatingOverlayService.start(getApplication())
        _toastMessage.value = if (ok) "Kayan kontrol paneli Metin2 üzerinde açıldı" else "Önce 'Diğer uygulamaların üzerinde göster' iznini verin"
        return ok
    }

    fun stopFloatingOverlay() {
        FloatingOverlayService.stop(getApplication())
        _toastMessage.value = "Kayan kontrol paneli kapatıldı"
    }

    fun handleMediaProjectionResult(resultCode: Int, data: Intent?) {
        if (data == null) {
            _toastMessage.value = "Ekran yakalama izni iptal edildi"
            return
        }
        // Android 14+ safe: foreground service starts synchronously with MEDIA_PROJECTION type BEFORE getMediaProjection
        MacroForegroundService.startWithProjection(getApplication(), resultCode, data)
        _toastMessage.value = "MediaProjection başlatılıyor..."
    }

    // --- AI Wizard ---
    fun attachAiImage(uri: Uri?, suggestedTag: String? = null) {
        _pendingAiImageUri.value = uri
        _pendingAiImageTag.value = suggestedTag
    }

    fun clearAiError() { _aiUiState.value = AiUiState.Idle }

    fun sendAiWizardPrompt(userText: String) {
        val text = userText.trim()
        val imageUri = _pendingAiImageUri.value
        val imageTag = _pendingAiImageTag.value
        if (text.isEmpty() && imageUri == null) return

        _pendingAiImageUri.value = null
        _pendingAiImageTag.value = null

        viewModelScope.launch {
            _aiUiState.value = AiUiState.Loading("İstek hazırlanıyor...")
            try {
                var savedPath: String? = null
                var scaledBitmap: Bitmap? = null

                if (imageUri != null) {
                    val saved = saveUriToInternalFile(imageUri, imageTag ?: "ai_frame")
                    savedPath = saved.first
                    scaledBitmap = saved.second?.let { modelRouter.downscaleForAi(it, 1280) }
                    if (!imageTag.isNullOrBlank()) {
                        repository.upsertTemplate(
                            VisualTemplateEntity(
                                id = "tpl_${UUID.randomUUID().toString().take(6)}",
                                name = imageTag,
                                tag = imageTag,
                                imagePath = savedPath,
                                minScore = 0.80f
                            )
                        )
                    }
                }

                val messageText = text.ifEmpty { "Ekran görüntüsünü analiz et (${imageTag ?: "oyun karesi"})" }
                repository.insertAiMessage(
                    AiSessionMessageEntity(
                        role = "USER",
                        text = messageText,
                        imagePath = savedPath,
                        imageLabel = imageTag
                    )
                )

                val recentHistory = repository.getAiMessages().takeLast(6)
                    .joinToString("\n") { "${it.role}: ${it.text.take(260)}" }
                val templateNames = templates.value.joinToString(", ") { it.name }.ifBlank { "Henüz şablon yok" }

                val promptContent = content {
                    if (scaledBitmap != null) image(scaledBitmap)
                    text(
                        """
                        Kullanıcı şablonları: $templateNames
                        Son konuşma özeti:
                        $recentHistory

                        Yeni kullanıcı mesajı: $messageText
                        ${if (!imageTag.isNullOrBlank()) "(Eklenen görsel etiketi: $imageTag)" else ""}
                        """.trimIndent()
                    )
                }

                val routed = modelRouter.runWizardTurn(promptContent) { status ->
                    _aiUiState.value = AiUiState.Loading(status)
                }

                val res = routed.value
                repository.insertAiMessage(
                    AiSessionMessageEntity(
                        role = "MODEL",
                        text = res.replyMessage,
                        modelUsed = routed.modelId,
                        detectedElementsJson = AiWizardSchema.encodeDetected(res.detectedElements),
                        missingRequestsJson = AiWizardSchema.encodeMissing(res.missingRequests),
                        generatedPlanJson = AiWizardSchema.encodePlan(res.generatedPlan),
                        isReadyToBuild = res.isReadyToBuild,
                        latencyMs = routed.latencyMs
                    )
                )
                repository.log("AI_WIZARD", "AI", "Yanıt (${routed.modelId}, ${routed.latencyMs}ms, failover=${routed.failoversUsed})")
                _aiUiState.value = AiUiState.Idle
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI Wizard request failed", e)
                val msg = e.localizedMessage ?: "Yapay zeka isteği başarısız oldu."
                _aiUiState.value = AiUiState.Error(msg)
                repository.log("AI_WIZARD", "ERROR", "AI hatası: $msg")
            }
        }
    }

    fun applyAiPlan(plan: AiGeneratedPlan, onOpenStudio: () -> Unit) {
        viewModelScope.launch {
            val id = "ai_${UUID.randomUUID().toString().take(8)}"
            val blocks = buildList {
                add(MacroBlock(type = BlockType.SCHEDULE_GUARD, title = plan.eventName, param1 = plan.startTime, param2 = plan.endTime))
                plan.targetKeywords.forEach { kw ->
                    add(MacroBlock(type = BlockType.OCR_FIND, title = "$kw Seç & Kes", param1 = kw))
                }
                add(MacroBlock(type = BlockType.ASYNC_WAIT, title = "Döngü Bekleme", param1 = "800"))
            }
            val safeLua = plan.luaCode.ifBlank { MacroBlockCompiler.compileToLua(plan.macroName, blocks) }
            val macro = MacroEntity(
                id = id,
                name = plan.macroName,
                description = plan.description,
                category = "AI_CUSTOM",
                sourceType = "AI_GENERATED",
                blocksJson = MacroBlockCompiler.toJson(blocks),
                luaCode = safeLua,
                maxCps = settings.value.globalMaxCps
            )
            repository.upsertMacro(macro)
            repository.upsertSchedule(
                ScheduleRuleEntity(
                    id = "sched_${UUID.randomUUID().toString().take(8)}",
                    macroId = id,
                    eventName = plan.eventName,
                    startTime = plan.startTime,
                    endTime = plan.endTime,
                    daysCsv = "1,2,3,4,5,6,7",
                    targetKeywordsCsv = plan.targetKeywords.joinToString(","),
                    isEnabled = true
                )
            )
            repository.setKv(id, "targets", plan.targetKeywords.joinToString(","), "STRING")
            repository.setKv(id, "event_window", "${plan.startTime}-${plan.endTime}", "STRING")
            repository.log(id, "AI", "AI otomasyon paketi kaydedildi: ${plan.macroName}")
            _selectedMacroId.value = id
            _studioViolations.value = ScriptPolicyGuard.scanScript(safeLua)
            _toastMessage.value = "Makro ve etkinlik takvimi eklendi!"
            onOpenStudio()
        }
    }

    fun resetAiChat() {
        viewModelScope.launch {
            repository.clearAiSession()
            repository.insertAiMessage(
                AiSessionMessageEntity(
                    role = "MODEL",
                    text = "Yeni oturum açıldı. Etkinlik saatlerini, HP/SP kurallarını ve hedefleri yazabilir veya ekran görüntüsü ekleyebilirsin.",
                    modelUsed = "hazır"
                )
            )
        }
    }

    // --- Vision Lab & Interactive Cropper ---
    fun loadVisionTestFrame(uri: Uri) {
        viewModelScope.launch {
            val saved = saveUriToInternalFile(uri, "vision_test")
            val bmp = saved.second ?: return@launch
            ScreenCaptureManager.setTestFrame(bmp)
            _visionState.value = _visionState.value.copy(
                sourceBitmap = bmp,
                sourceLabel = "Test karesi (${bmp.width}x${bmp.height})",
                sampledPixel = VisionEngine.samplePixel(bmp, bmp.width / 2, bmp.height / 2),
                lastMatchResult = null,
                ocrHits = emptyList(),
                ocrFullText = "",
                statusMessage = "Kare yüklendi. Piksel, Kırpma (Şablon), ROI veya OCR testi kullanabilirsin."
            )
        }
    }

    fun loadLiveCaptureToVisionLab() {
        val frame = ScreenCaptureManager.getCurrentFrame()
        if (frame == null) {
            _visionState.value = _visionState.value.copy(
                statusMessage = "Aktif ekran yakalama karesi yok. Önce Ekran Yakala veya Kare Seç kullanın."
            )
            return
        }
        _visionState.value = _visionState.value.copy(
            sourceBitmap = frame,
            sourceLabel = "Canlı kare (${frame.width}x${frame.height})",
            sampledPixel = VisionEngine.samplePixel(frame, frame.width / 2, frame.height / 2),
            statusMessage = "Canlı ekran karesi yüklendi."
        )
    }

    fun cropAndSaveTemplate(
        leftN: Float, topN: Float, rightN: Float, bottomN: Float,
        name: String, minScore: Float
    ) {
        val src = _visionState.value.sourceBitmap ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val x1 = (minOf(leftN, rightN).coerceIn(0f, 1f) * src.width).toInt()
            val y1 = (minOf(topN, bottomN).coerceIn(0f, 1f) * src.height).toInt()
            val x2 = (maxOf(leftN, rightN).coerceIn(0f, 1f) * src.width).toInt()
            val y2 = (maxOf(topN, bottomN).coerceIn(0f, 1f) * src.height).toInt()
            val w = (x2 - x1).coerceAtLeast(16).coerceAtMost(src.width - x1)
            val h = (y2 - y1).coerceAtLeast(16).coerceAtMost(src.height - y1)
            val cropped = Bitmap.createBitmap(src, x1, y1, w, h)
            val dir = File(getApplication<Application>().filesDir, "templates").apply { mkdirs() }
            val cleanName = name.trim().ifBlank { "kirpma_${templates.value.size + 1}" }
            val safe = cleanName.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24)
            val file = File(dir, "${safe}_${System.currentTimeMillis()}.png")
            FileOutputStream(file).use { out -> cropped.compress(Bitmap.CompressFormat.PNG, 95, out) }
            cropped.recycle()
            val tpl = VisualTemplateEntity(
                id = "tpl_${UUID.randomUUID().toString().take(6)}",
                name = cleanName,
                tag = safe.lowercase(),
                imagePath = file.absolutePath,
                minScore = minScore
            )
            repository.upsertTemplate(tpl)
            _visionState.value = _visionState.value.copy(
                selectedTemplateId = tpl.id,
                statusMessage = "Kırpılan şablon kaydedildi: $cleanName (${w}x${h}px)"
            )
        }
    }

    fun applyRoiToSelectedTemplate(leftN: Float, topN: Float, rightN: Float, bottomN: Float) {
        val src = _visionState.value.sourceBitmap ?: return
        val tplId = _visionState.value.selectedTemplateId ?: templates.value.firstOrNull()?.id ?: return
        val tpl = templates.value.firstOrNull { it.id == tplId } ?: return
        viewModelScope.launch {
            val x1 = (minOf(leftN, rightN).coerceIn(0f, 1f) * src.width).toInt()
            val y1 = (minOf(topN, bottomN).coerceIn(0f, 1f) * src.height).toInt()
            val w = ((maxOf(leftN, rightN) - minOf(leftN, rightN)).coerceIn(0.05f, 1f) * src.width).toInt()
            val h = ((maxOf(topN, bottomN) - minOf(topN, bottomN)).coerceIn(0.05f, 1f) * src.height).toInt()
            repository.upsertTemplate(tpl.copy(roiX = x1, roiY = y1, roiWidth = w, roiHeight = h))
            _visionState.value = _visionState.value.copy(
                statusMessage = "ROI güncellendi (${tpl.name}): x=$x1 y=$y1 ${w}x${h}"
            )
        }
    }

    fun testHpBarPercent(leftN: Float, yN: Float, rightN: Float, hexColor: String = "#DC2626") {
        val src = _visionState.value.sourceBitmap ?: return
        val x1 = (leftN.coerceIn(0f, 1f) * src.width).toInt()
        val x2 = (rightN.coerceIn(0f, 1f) * src.width).toInt()
        val y = (yN.coerceIn(0f, 1f) * src.height).toInt()
        val pct = VisionEngine.readBarPercent(src, x1, y, x2, y, hexColor, 75)
        _visionState.value = _visionState.value.copy(
            barPercentSample = pct,
            statusMessage = "Vision.barPercent($x1,$y,$x2,$y,\"$hexColor\") -> %${"%.1f".format(pct)}"
        )
    }

    fun addVisualTemplate(uri: Uri, name: String, minScore: Float) {
        viewModelScope.launch {
            val cleanName = name.trim().ifBlank { "sablon_${templates.value.size + 1}" }
            val saved = saveUriToInternalFile(uri, cleanName)
            val tpl = VisualTemplateEntity(
                id = "tpl_${UUID.randomUUID().toString().take(6)}",
                name = cleanName,
                tag = cleanName.lowercase().replace(' ', '_'),
                imagePath = saved.first,
                minScore = minScore
            )
            repository.upsertTemplate(tpl)
            _visionState.value = _visionState.value.copy(
                selectedTemplateId = tpl.id,
                statusMessage = "Şablon eklendi: $cleanName (mScore >= ${"%.2f".format(minScore)})"
            )
        }
    }

    fun updateTemplateScore(tpl: VisualTemplateEntity, score: Float) {
        viewModelScope.launch { repository.upsertTemplate(tpl.copy(minScore = score)) }
    }

    fun deleteTemplate(id: String) {
        viewModelScope.launch { repository.deleteTemplate(id) }
    }

    fun selectTemplateForTest(id: String) {
        _visionState.value = _visionState.value.copy(selectedTemplateId = id)
    }

    fun updateOcrKeyword(keyword: String) {
        _visionState.value = _visionState.value.copy(ocrKeyword = keyword)
    }

    fun samplePixelAtNormalized(nx: Float, ny: Float) {
        val bmp = _visionState.value.sourceBitmap ?: return
        val x = (bmp.width * nx.coerceIn(0f, 1f)).toInt()
        val y = (bmp.height * ny.coerceIn(0f, 1f)).toInt()
        val sample = VisionEngine.samplePixel(bmp, x, y)
        RuntimeBus.update { it.copy(lastPixelHex = sample.hex, lastPickedCoord = "($x,$y) ${sample.hex}") }
        _visionState.value = _visionState.value.copy(
            sampledPixel = sample,
            statusMessage = "Color.pixel($x, $y) -> ${sample.hex}"
        )
    }

    fun runVisionOcrTest() {
        val bmp = _visionState.value.sourceBitmap ?: ScreenCaptureManager.getCurrentFrame()
        if (bmp == null) {
            _visionState.value = _visionState.value.copy(statusMessage = "Önce bir test karesi yükleyin veya MediaProjection başlatın.")
            return
        }
        viewModelScope.launch {
            _visionState.value = _visionState.value.copy(isBusy = true, statusMessage = "ML Kit OCR çalışıyor...")
            val (fullText, hits) = withContext(Dispatchers.IO) { VisionEngine.recognizeText(bmp) }
            val kwHit = VisionEngine.findAllKeywords(hits, _visionState.value.ocrKeyword, bmp.width, bmp.height).firstOrNull()
            RuntimeBus.update { it.copy(lastOcrPreview = fullText.take(80).ifBlank { "Metin yok" }) }
            repository.log("VISION_LAB", "OCR", "Bulunan satır: ${hits.size}, aranan: '${_visionState.value.ocrKeyword}'")
            _visionState.value = _visionState.value.copy(
                isBusy = false,
                ocrFullText = fullText,
                ocrHits = hits,
                statusMessage = if (kwHit != null) "En yakın eşleşme: '${kwHit.text}' -> (${kwHit.centerX}, ${kwHit.centerY})"
                else "${hits.size} metin satırı okundu."
            )
        }
    }

    fun runTemplateMatchTest() {
        val bmp = _visionState.value.sourceBitmap ?: ScreenCaptureManager.getCurrentFrame()
        val tplId = _visionState.value.selectedTemplateId ?: templates.value.firstOrNull()?.id
        val tpl = templates.value.firstOrNull { it.id == tplId }
        if (bmp == null || tpl == null) {
            _visionState.value = _visionState.value.copy(statusMessage = "Test için hem kaynak kare hem de şablon görseli gerekli.")
            return
        }
        viewModelScope.launch {
            _visionState.value = _visionState.value.copy(isBusy = true, statusMessage = "Kaydırmalı pencere taraması...")
            val result = withContext(Dispatchers.IO) {
                val tplBmp = BitmapFactory.decodeFile(tpl.imagePath) ?: return@withContext null
                val roi = if (tpl.roiWidth > 0 && tpl.roiHeight > 0) {
                    android.graphics.Rect(tpl.roiX, tpl.roiY, tpl.roiX + tpl.roiWidth, tpl.roiY + tpl.roiHeight)
                } else null
                val res = VisionEngine.matchTemplate(bmp, tplBmp, tpl.minScore.toDouble(), roi)
                tplBmp.recycle()
                res
            }
            if (result != null) {
                repository.log("VISION_LAB", "MATCH", "${tpl.name}: found=${result.found}, mScore=${"%.2f".format(result.score)}")
            }
            _visionState.value = _visionState.value.copy(
                isBusy = false,
                lastMatchResult = result,
                statusMessage = result?.let {
                    if (it.found) "BULUNDU! mScore=${"%.2f".format(it.score)} (${it.x}, ${it.y})"
                    else "Eşiğin altında: mScore=${"%.2f".format(it.score)} / ${"%.2f".format(tpl.minScore)}"
                } ?: "Şablon dosyası okunamadı."
            )
        }
    }

    // --- KV, Schedules, Settings, Security ---
    fun upsertKv(macroId: String, key: String, value: String, type: String) {
        if (macroId.isBlank() || key.isBlank()) return
        viewModelScope.launch {
            repository.setKv(macroId, key.trim(), value, type)
            _toastMessage.value = "KV kaydedildi: [$macroId] $key"
        }
    }

    fun deleteKv(macroId: String, key: String) {
        viewModelScope.launch { repository.deleteKv(macroId, key) }
    }

    fun upsertSchedule(eventName: String, macroId: String, startTime: String, endTime: String, targets: String) {
        if (eventName.isBlank() || macroId.isBlank()) return
        viewModelScope.launch {
            repository.upsertSchedule(
                ScheduleRuleEntity(
                    id = "sched_${UUID.randomUUID().toString().take(8)}",
                    macroId = macroId,
                    eventName = eventName.trim(),
                    startTime = startTime.trim(),
                    endTime = endTime.trim(),
                    daysCsv = "1,2,3,4,5,6,7",
                    targetKeywordsCsv = targets.trim(),
                    isEnabled = true
                )
            )
            _toastMessage.value = "Etkinlik kuralı eklendi: $eventName"
        }
    }

    fun toggleSchedule(id: String, enabled: Boolean) {
        viewModelScope.launch { repository.setScheduleEnabled(id, enabled) }
    }

    fun deleteSchedule(id: String) {
        viewModelScope.launch { repository.deleteSchedule(id) }
    }

    fun setGlobalMaxCps(cps: Int) {
        viewModelScope.launch {
            preferencesStore.setGlobalMaxCps(cps)
            luaEngine.rateLimiter.maxActionsPerSecond = cps.coerceIn(10, 180)
            RuntimeBus.update { it.copy(maxCpsLimit = cps.coerceIn(10, 180)) }
        }
    }

    fun setHudEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setHudEnabled(enabled) }
    }

    fun setHudOpacity(opacity: Float) {
        viewModelScope.launch { preferencesStore.setHudOpacity(opacity) }
    }

    fun clearLogs() { viewModelScope.launch { repository.clearLogs() } }

    fun testSsrfGuard(url: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = ScriptPolicyGuard.validateOutboundUrl(url)
            _ssrfTestOutput.value = result.fold(
                onSuccess = { "İZİN VERİLDİ: ${it.host} (harici genel IP)" },
                onFailure = { "ENGELLENDİ: ${it.message}" }
            )
        }
    }

    private suspend fun saveUriToInternalFile(uri: Uri, prefix: String): Pair<String, Bitmap?> =
        withContext(Dispatchers.IO) {
            val dir = File(getApplication<Application>().filesDir, "templates").apply { mkdirs() }
            val safePrefix = prefix.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24)
            val target = File(dir, "${safePrefix}_${System.currentTimeMillis()}.jpg")
            val bmp = getApplication<Application>().contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
            if (bmp != null) {
                FileOutputStream(target).use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
                }
            }
            target.absolutePath to bmp
        }
}
