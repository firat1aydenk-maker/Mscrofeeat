package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Accessibility
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ai.ModelHealthStatus
import com.example.ai.RouterState
import com.example.data.local.AppSettings
import com.example.data.local.MacroEntity
import com.example.data.local.MacroKvEntryEntity
import com.example.data.local.ScheduleRuleEntity
import com.example.engine.ScriptPolicyGuard
import com.example.service.FloatingOverlayService
import com.example.service.RuntimeSnapshot
import com.example.ui.components.ObsidianCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.RoseError
import com.example.ui.theme.SteelMuted
import com.example.ui.theme.TealBright

@Composable
fun SystemScreen(
    initialTab: Int,
    macros: List<MacroEntity>,
    kvEntries: List<MacroKvEntryEntity>,
    schedules: List<ScheduleRuleEntity>,
    settings: AppSettings,
    runtime: RuntimeSnapshot,
    routerState: RouterState,
    ssrfTestOutput: String?,
    onRequestMediaProjection: () -> Unit,
    onRequestNotificationPerm: () -> Unit,
    onToggleOverlay: () -> Unit,
    onStartFgs: () -> Unit,
    onStopFgs: () -> Unit,
    onSetMaxCps: (Int) -> Unit,
    onSetHudEnabled: (Boolean) -> Unit,
    onSetHudOpacity: (Float) -> Unit,
    onPinModel: (String) -> Unit,
    onToggleModelEnabled: (String) -> Unit,
    onMoveModelPriority: (String, Int) -> Unit,
    onPingAllModels: () -> Unit,
    onResetCooldowns: () -> Unit,
    onUpsertKv: (String, String, String, String) -> Unit,
    onDeleteKv: (String, String) -> Unit,
    onUpsertSchedule: (String, String, String, String, String) -> Unit,
    onToggleSchedule: (String, Boolean) -> Unit,
    onDeleteSchedule: (String) -> Unit,
    onTestSsrf: (String) -> Unit
) {
    val context = LocalContext.current
    var activeTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    val tabs = listOf("Servis", "AI Modelleri", "KV Depo", "Takvim", "Güvenlik")

    Column(modifier = Modifier.fillMaxSize().padding(top = 8.dp)) {
        Text(
            text = "Sistem & Altyapı",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        Spacer(Modifier.height(8.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(tabs.indices.toList()) { idx ->
                FilterChip(
                    selected = activeTab == idx,
                    onClick = { activeTab = idx },
                    label = { Text(tabs[idx]) },
                    modifier = Modifier.testTag("system_tab_$idx")
                )
            }
        }

        when (activeTab) {
            0 -> ServicesTab(
                runtime = runtime,
                settings = settings,
                onOpenAccessibility = {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                },
                onRequestMediaProjection = onRequestMediaProjection,
                onRequestNotificationPerm = onRequestNotificationPerm,
                onToggleOverlay = onToggleOverlay,
                onStartFgs = onStartFgs,
                onStopFgs = onStopFgs,
                onSetMaxCps = onSetMaxCps,
                onSetHudEnabled = onSetHudEnabled,
                onSetHudOpacity = onSetHudOpacity
            )
            1 -> AiModelsHealthTab(
                routerState = routerState,
                onPinModel = onPinModel,
                onToggleEnabled = onToggleModelEnabled,
                onMovePriority = onMoveModelPriority,
                onPingAll = onPingAllModels,
                onResetCooldowns = onResetCooldowns
            )
            2 -> KvStoreTab(
                macros = macros,
                entries = kvEntries,
                onUpsert = onUpsertKv,
                onDelete = onDeleteKv
            )
            3 -> SchedulesTab(
                macros = macros,
                schedules = schedules,
                onUpsert = onUpsertSchedule,
                onToggle = onToggleSchedule,
                onDelete = onDeleteSchedule
            )
            4 -> SecurityTab(
                runtime = runtime,
                ssrfTestOutput = ssrfTestOutput,
                onTestSsrf = onTestSsrf
            )
        }
    }
}

@Composable
private fun ServicesTab(
    runtime: RuntimeSnapshot,
    settings: AppSettings,
    onOpenAccessibility: () -> Unit,
    onRequestMediaProjection: () -> Unit,
    onRequestNotificationPerm: () -> Unit,
    onToggleOverlay: () -> Unit,
    onStartFgs: () -> Unit,
    onStopFgs: () -> Unit,
    onSetMaxCps: (Int) -> Unit,
    onSetHudEnabled: (Boolean) -> Unit,
    onSetHudOpacity: (Float) -> Unit
) {
    val context = LocalContext.current
    val canDrawOverlay = FloatingOverlayService.canDraw(context)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Accessibility, contentDescription = null, tint = EmeraldBright)
                    Text("AccessibilityService (Köprü Katmanı)", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    StatusPill(
                        label = if (runtime.accessibilityConnected) "BAĞLI" else "KAPALI",
                        dotColor = if (runtime.accessibilityConnected) EmeraldBright else AmberWarning
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Dokunma sinyalleri (dispatchGesture) ve pencere olayları için Android erişilebilirlik ayarlarından Macro Harler servisini açın.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Son pencere: ${runtime.lastWindowPackage}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TealBright
                )
                Spacer(Modifier.height(10.dp))
                Button(onClick = onOpenAccessibility, modifier = Modifier.fillMaxWidth().testTag("open_accessibility_settings_button")) {
                    Text("Erişilebilirlik Ayarlarını Aç")
                }
            }
        }

        item {
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.ScreenShare, contentDescription = null, tint = TealBright)
                    Text("MediaProjection & Foreground Service", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    StatusPill(
                        label = if (runtime.mediaProjectionActive) "AKTİF" else "PASİF",
                        dotColor = if (runtime.mediaProjectionActive) EmeraldBright else RoseError
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onRequestMediaProjection, modifier = Modifier.weight(1f).testTag("start_projection_button")) {
                        Text("Ekran Yakala")
                    }
                    OutlinedButton(
                        onClick = { if (runtime.foregroundServiceRunning) onStopFgs() else onStartFgs() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (runtime.foregroundServiceRunning) "FGS Durdur" else "FGS Başlat")
                    }
                }
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = onRequestNotificationPerm) {
                    Text("Bildirim İznini Kontrol Et (Doze Koruması)")
                }
            }
        }

        item {
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Layers, contentDescription = null, tint = EmeraldBright)
                    Text("Kayan Kontrol Paneli (Overlay)", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    StatusPill(
                        label = when {
                            runtime.overlayActive -> "AÇIK"
                            canDrawOverlay -> "HAZIR"
                            else -> "İZİN YOK"
                        },
                        dotColor = when {
                            runtime.overlayActive -> EmeraldBright
                            canDrawOverlay -> TealBright
                            else -> AmberWarning
                        }
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Metin2 üzerinde sürüklenebilir Başlat / Duraklat / Durdur paneli, hedef koordinat & renk seçici (Crosshair), hızlı OCR ve aksiyon kayıtçısı sunar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!canDrawOverlay) {
                        Button(
                            onClick = {
                                val intent = Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                )
                                context.startActivity(intent)
                            },
                            modifier = Modifier.weight(1f).testTag("open_overlay_permission_button")
                        ) {
                            Text("İzin Ver")
                        }
                    }
                    OutlinedButton(
                        onClick = onToggleOverlay,
                        modifier = Modifier.weight(1f).testTag("toggle_overlay_button")
                    ) {
                        Text(if (runtime.overlayActive) "Paneli Kapat" else "Kayan Paneli Aç")
                    }
                }
                if (runtime.lastPickedCoord.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Son seçilen nokta: ${runtime.lastPickedCoord}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TealBright
                    )
                }
            }
        }

        item {
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Speed, contentDescription = null, tint = AmberWarning)
                    Text("Hız Limiti (RateLimiter) & HUD", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Maksimum Tıklama Limiti: ${settings.globalMaxCps} CPS (tavan 180)",
                    style = MaterialTheme.typography.labelMedium,
                    color = EmeraldBright
                )
                Slider(
                    value = settings.globalMaxCps.toFloat(),
                    onValueChange = { onSetMaxCps(it.toInt()) },
                    valueRange = 10f..180f
                )
                Text(
                    text = "Toplam gönderilen aksiyon: ${runtime.totalActionsSent} · RATE_LIMIT: ${runtime.rateLimitHits}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Uygulama İçi Yüzen HUD Rozeti", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = settings.hudEnabled, onCheckedChange = onSetHudEnabled)
                }
                Text("HUD Opaklığı: ${(settings.hudOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = settings.hudOpacity,
                    onValueChange = onSetHudOpacity,
                    valueRange = 0.4f..1.0f
                )
            }
        }
    }
}

@Composable
private fun AiModelsHealthTab(
    routerState: RouterState,
    onPinModel: (String) -> Unit,
    onToggleEnabled: (String) -> Unit,
    onMovePriority: (String, Int) -> Unit,
    onPingAll: () -> Unit,
    onResetCooldowns: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ObsidianCard(
                borderColor = EmeraldBright.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Akıllı Kota Rotasyonu & Sabit Model", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Ücretsiz kota dolduğunda (429 / 503 / zaman aşımı) sıradaki model otomatik denenir. Çalışan ilk model sabitlenir ve bir sonraki istekte doğrudan onunla devam edilir.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill(label = "Aktif: ${routerState.activeModelId}", dotColor = EmeraldBright)
                    StatusPill(label = "Geçiş: ${routerState.totalFailovers}", dotColor = TealBright)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onPingAll,
                        enabled = !routerState.isTestingModels,
                        modifier = Modifier.weight(1f).testTag("ping_all_models_button")
                    ) {
                        if (routerState.isTestingModels) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text("Modelleri Test Et")
                    }
                    OutlinedButton(onClick = onResetCooldowns, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Sıfırla")
                    }
                }
            }
        }

        items(routerState.models, key = { it.spec.id }) { entry ->
            val cooldownSec = entry.cooldownSecondsRemaining(routerState.nowMs)
            val (label, color) = when {
                !entry.isEnabled -> "DEVRE DIŞI" to SteelMuted
                cooldownSec > 0 -> "KOTA/BEKLE (${cooldownSec}sn)" to AmberWarning
                entry.status == ModelHealthStatus.ERROR -> "HATA" to RoseError
                entry.isPinnedActive -> "AKTİF (SABİT)" to EmeraldBright
                else -> "HAZIR" to TealBright
            }

            ObsidianCard(
                borderColor = if (entry.isPinnedActive) EmeraldBright else MaterialTheme.colorScheme.outline,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(entry.spec.displayName, style = MaterialTheme.typography.titleSmall)
                        Text("${entry.spec.id} · ${entry.spec.roleLabel}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = entry.isEnabled, onCheckedChange = { onToggleEnabled(entry.spec.id) })
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(label = label, dotColor = color, pulsing = entry.isPinnedActive && routerState.isRouting)
                    if (entry.lastLatencyMs > 0) {
                        Text("${entry.lastLatencyMs}ms", style = MaterialTheme.typography.labelSmall, color = TealBright)
                    }
                }
                if (entry.lastErrorSummary.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text("Son durum: ${entry.lastErrorSummary}", style = MaterialTheme.typography.labelSmall, color = AmberWarning)
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onMovePriority(entry.spec.id, -1) }) {
                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "Önceliği yükselt", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { onMovePriority(entry.spec.id, 1) }) {
                        Icon(Icons.Rounded.ArrowDownward, contentDescription = "Önceliği düşür", modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(
                        onClick = { onPinModel(entry.spec.id) },
                        enabled = entry.isEnabled && !entry.isPinnedActive
                    ) {
                        Icon(Icons.Rounded.PushPin, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (entry.isPinnedActive) "Sabitlendi" else "Sabitle")
                    }
                }
            }
        }
    }
}

@Composable
private fun KvStoreTab(
    macros: List<MacroEntity>,
    entries: List<MacroKvEntryEntity>,
    onUpsert: (String, String, String, String) -> Unit,
    onDelete: (String, String) -> Unit
) {
    var selectedMacroId by remember(macros) { mutableStateOf(macros.firstOrNull()?.id.orEmpty()) }
    var showAddDialog by remember { mutableStateOf(false) }
    val filtered = remember(entries, selectedMacroId) {
        if (selectedMacroId.isBlank()) entries else entries.filter { it.macroId == selectedMacroId }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("İzole SQLite KV Deposu", style = MaterialTheme.typography.titleMedium)
            Text("Her makro ID kendi anahtar-değer çiftlerini ayrı kapsamda saklar.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(macros, key = { it.id }) { m ->
                    FilterChip(
                        selected = m.id == selectedMacroId,
                        onClick = { selectedMacroId = m.id },
                        label = { Text(m.id, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(onClick = { showAddDialog = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Anahtar-Değer Ekle")
            }
        }

        items(filtered, key = { "${it.macroId}:${it.key}" }) { kv ->
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${kv.key} = ${kv.value}", style = MaterialTheme.typography.labelMedium, color = EmeraldBright)
                        Text("macroId: ${kv.macroId} · tip: ${kv.valueType}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { onDelete(kv.macroId, kv.key) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "KV kaydını sil", tint = RoseError, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var key by remember { mutableStateOf("") }
        var value by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("KV Kaydı Ekle ($selectedMacroId)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = key, onValueChange = { key = it }, label = { Text("Anahtar (key)") }, singleLine = true)
                    OutlinedTextField(value = value, onValueChange = { value = it }, label = { Text("Değer (value)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    onUpsert(selectedMacroId.ifBlank { macros.firstOrNull()?.id.orEmpty() }, key, value, "STRING")
                    showAddDialog = false
                }) { Text("Kaydet") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("İptal") } }
        )
    }
}

@Composable
private fun SchedulesTab(
    macros: List<MacroEntity>,
    schedules: List<ScheduleRuleEntity>,
    onUpsert: (String, String, String, String, String) -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onDelete: (String) -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Button(onClick = { showAddDialog = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Yeni Etkinlik Zamanı Ekle")
            }
        }

        items(schedules, key = { it.id }) { rule ->
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(rule.eventName, style = MaterialTheme.typography.titleSmall)
                        Text("${rule.startTime}–${rule.endTime} · Hedefler: ${rule.targetKeywordsCsv}", style = MaterialTheme.typography.labelSmall, color = AmberWarning)
                        Text("Bağlı makro: ${rule.macroId}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = rule.isEnabled, onCheckedChange = { onToggle(rule.id, it) })
                    IconButton(onClick = { onDelete(rule.id) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Kuralı sil", tint = RoseError, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var eventName by remember { mutableStateOf("Buz Metin Etkinliği") }
        var startTime by remember { mutableStateOf("21:00") }
        var endTime by remember { mutableStateOf("22:30") }
        var targets by remember { mutableStateOf("Buz Metin,Kamış Metni") }
        val macroId = macros.firstOrNull()?.id.orEmpty()
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Etkinlik Kuralı Ekle") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = eventName, onValueChange = { eventName = it }, label = { Text("Etkinlik Adı") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = startTime, onValueChange = { startTime = it }, label = { Text("Başlangıç") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = endTime, onValueChange = { endTime = it }, label = { Text("Bitiş") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(value = targets, onValueChange = { targets = it }, label = { Text("Hedefler (virgülle)") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    onUpsert(eventName, macroId, startTime, endTime, targets)
                    showAddDialog = false
                }) { Text("Kaydet") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("İptal") } }
        )
    }
}

@Composable
private fun SecurityTab(
    runtime: RuntimeSnapshot,
    ssrfTestOutput: String?,
    onTestSsrf: (String) -> Unit
) {
    var testUrl by remember { mutableStateOf("http://127.0.0.1:8080/admin") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ObsidianCard(borderColor = EmeraldBright.copy(alpha = 0.4f), modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = EmeraldBright)
                    Text("ScriptPolicyGuard Beyaz Liste", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "os.*, io.*, debug.*, luajava, require, loadfile ve System.reboot engellidir. Engellenen ihlal sayısı: ${runtime.policyBlocks}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                ScriptPolicyGuard.whitelistedApis.forEach { api ->
                    Text("✓ $api", style = MaterialTheme.typography.labelSmall, color = TealBright)
                }
            }
        }

        item {
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Security, contentDescription = null, tint = AmberWarning)
                    Text("SSRF Koruması Testi", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Request.get modülü localhost, 127.0.0.1, 10.x, 172.16-31.x ve 192.168.x adreslerini engeller.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = testUrl,
                    onValueChange = { testUrl = it },
                    label = { Text("Test URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ssrf_test_input")
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = { onTestSsrf(testUrl) }, modifier = Modifier.fillMaxWidth().testTag("ssrf_test_button")) {
                    Text("Bağlantı Kontrolünü Test Et")
                }
                if (!ssrfTestOutput.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = ssrfTestOutput,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (ssrfTestOutput.startsWith("ENGELLENDİ")) EmeraldBright else AmberWarning
                    )
                }
            }
        }
    }
}
