package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.ai.RouterState
import com.example.data.local.MacroEntity
import com.example.data.local.ScheduleRuleEntity
import com.example.service.RuntimeSnapshot
import com.example.ui.components.ObsidianCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RoseError
import com.example.ui.theme.TealBright

@Composable
fun DashboardScreen(
    macros: List<MacroEntity>,
    schedules: List<ScheduleRuleEntity>,
    runtime: RuntimeSnapshot,
    routerState: RouterState,
    onRunMacro: (MacroEntity) -> Unit,
    onStopMacro: () -> Unit,
    onEditMacro: (MacroEntity) -> Unit,
    onCloneMacro: (MacroEntity) -> Unit,
    onShareMacro: (MacroEntity) -> Unit,
    onDeleteMacro: (String) -> Unit,
    onCreateMacro: (String, String) -> Unit,
    onImportMacroJson: (String) -> Unit,
    onToggleOverlay: () -> Unit,
    onOpenAiWizard: () -> Unit,
    onOpenSystemSettings: () -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newDesc by remember { mutableStateOf("") }
    var importJsonText by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("dashboard_list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 7.8f)
                    .clip(RoundedCornerShape(18.dp))
            ) {
                val previewPainter = if (LocalInspectionMode.current) {
                    painterResource(R.drawable.img_macro_hero_banner_1798211903378)
                } else null
                AsyncImage(
                    model = R.drawable.img_macro_hero_banner_1798211903378,
                    contentDescription = "Macro Harler komuta merkezi arka planı",
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier.fillMaxSize().background(
                        Brush.horizontalGradient(
                            colors = listOf(ObsidianBg.copy(alpha = 0.96f), ObsidianBg.copy(alpha = 0.72f), Color.Transparent)
                        )
                    )
                )
                Column(modifier = Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.SpaceBetween) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        StatusPill(
                            label = if (runtime.isRunning) "AKTİF ÇALIŞIYOR" else "TAM OTOMASYON",
                            dotColor = if (runtime.isRunning) EmeraldBright else TealBright,
                            pulsing = runtime.isRunning
                        )
                        StatusPill(
                            label = "${runtime.currentCps}/${runtime.maxCpsLimit} CPS",
                            dotColor = if (runtime.currentCps > 150) AmberWarning else EmeraldBright
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Macro Harler", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onBackground)
                        Text(
                            "Metin2 için kayan HUD, koordinat kaydedici, HP/SP + OCR, Anti-Stuck ve Gemini AI",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2
                        )
                    }
                }
            }
        }

        // Live Service Telemetry + Quick Floating Overlay Toggle
        item {
            ObsidianCard(onClick = onOpenSystemSettings, modifier = Modifier.fillMaxWidth().testTag("telemetry_strip_card")) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("ÇALIŞMA ZAMANI TELEMETRİSİ", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${"%.1f".format(runtime.memoryUsedMb)} MB RAM", style = MaterialTheme.typography.labelSmall, color = TealBright)
                }
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill(label = if (runtime.accessibilityConnected) "A11y Açık" else "A11y Kapalı", dotColor = if (runtime.accessibilityConnected) EmeraldBright else AmberWarning)
                    StatusPill(label = if (runtime.mediaProjectionActive) "Ekran Aktif" else "Ekran Yok", dotColor = if (runtime.mediaProjectionActive) EmeraldBright else RoseError)
                    StatusPill(label = if (runtime.overlayActive) "HUD Açık" else "HUD Kapalı", dotColor = if (runtime.overlayActive) EmeraldBright else AmberWarning)
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(label = "AI: ${routerState.activeModelId}", dotColor = EmeraldBright)
                    OutlinedButton(onClick = onToggleOverlay, modifier = Modifier.testTag("dashboard_overlay_toggle")) {
                        Icon(Icons.Rounded.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (runtime.overlayActive) "HUD Kapat" else "Kayan HUD")
                    }
                }
            }
        }

        // AI Setup CTA
        item {
            ObsidianCard(
                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
                onClick = onOpenAiWizard,
                modifier = Modifier.fillMaxWidth().testTag("dashboard_ai_cta")
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = "AI Otomasyon Sihirbazı", tint = EmeraldBright, modifier = Modifier.size(28.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Gemini ile Akıllı Otomasyon Kur", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Etkinlik saatleri, HP iksir kuralı ve ekran görüntüsüyle tam Lua + zamanlayıcı oluştur.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        val activeSchedule = schedules.firstOrNull { it.isEnabled }
        if (activeSchedule != null) {
            item {
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.Schedule, contentDescription = null, tint = AmberWarning, modifier = Modifier.size(22.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(activeSchedule.eventName, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${activeSchedule.startTime}–${activeSchedule.endTime} · ${activeSchedule.targetKeywordsCsv}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        StatusPill(label = "ZAMANLI", dotColor = AmberWarning)
                    }
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Makrolarım (${macros.size})", style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { showImportDialog = true }, modifier = Modifier.testTag("import_macro_button")) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("İçe Aktar")
                    }
                    OutlinedButton(onClick = { showCreateDialog = true }, modifier = Modifier.testTag("create_macro_button")) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Yeni")
                    }
                }
            }
        }

        items(macros, key = { it.id }) { macro ->
            val isRunningThis = runtime.isRunning && runtime.activeMacroId == macro.id
            MacroItemCard(
                macro = macro,
                isRunning = isRunningThis,
                onRun = { onRunMacro(macro) },
                onStop = onStopMacro,
                onEdit = { onEditMacro(macro) },
                onClone = { onCloneMacro(macro) },
                onShare = { onShareMacro(macro) },
                onDelete = { onDeleteMacro(macro.id) }
            )
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Yeni Makro Oluştur") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = newName, onValueChange = { newName = it }, label = { Text("Makro Adı") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("new_macro_name_input"))
                    OutlinedTextField(value = newDesc, onValueChange = { newDesc = it }, label = { Text("Açıklama") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    onCreateMacro(newName, newDesc)
                    newName = ""
                    newDesc = ""
                    showCreateDialog = false
                }, modifier = Modifier.testTag("confirm_create_macro_button")) { Text("Oluştur") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("İptal") } }
        )
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("JSON Makro İçe Aktar") },
            text = {
                OutlinedTextField(
                    value = importJsonText,
                    onValueChange = { importJsonText = it },
                    label = { Text("Dışa aktarılan JSON'u yapıştır") },
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth().height(160.dp)
                )
            },
            confirmButton = {
                Button(onClick = {
                    onImportMacroJson(importJsonText)
                    importJsonText = ""
                    showImportDialog = false
                }) { Text("İçe Aktar") }
            },
            dismissButton = { TextButton(onClick = { showImportDialog = false }) { Text("İptal") } }
        )
    }
}

@Composable
private fun MacroItemCard(
    macro: MacroEntity,
    isRunning: Boolean,
    onRun: () -> Unit,
    onStop: () -> Unit,
    onEdit: () -> Unit,
    onClone: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val (catIcon, catColor) = when {
        macro.sourceType == "MASTER" -> Icons.Rounded.AutoAwesome to EmeraldBright
        macro.category == "OCR" -> Icons.Rounded.DocumentScanner to TealBright
        macro.category == "ROTATION" -> Icons.Rounded.Loop to EmeraldBright
        macro.category == "TEMPLATE" -> Icons.Rounded.ImageSearch to AmberWarning
        else -> Icons.Rounded.AutoAwesome to EmeraldBright
    }

    ObsidianCard(
        borderColor = if (isRunning) EmeraldBright else if (macro.sourceType == "MASTER") EmeraldBright.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline,
        onClick = onEdit,
        modifier = Modifier.fillMaxWidth().testTag("macro_card_${macro.id}")
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(catColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(catIcon, contentDescription = macro.category, tint = catColor, modifier = Modifier.size(22.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(macro.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${macro.sourceType} · ${macro.maxCps} CPS", style = MaterialTheme.typography.labelSmall, color = catColor)
            }
            StatusPill(
                label = if (isRunning) "ÇALIŞIYOR" else macro.lastStatus,
                dotColor = when {
                    isRunning -> EmeraldBright
                    macro.lastStatus == "HATA" -> RoseError
                    else -> TealBright
                },
                pulsing = isRunning
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(macro.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (isRunning) {
                Button(onClick = onStop, colors = ButtonDefaults.buttonColors(containerColor = RoseError), modifier = Modifier.testTag("stop_macro_${macro.id}")) {
                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Durdur")
                }
            } else {
                Button(onClick = onRun, modifier = Modifier.testTag("run_macro_${macro.id}")) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Çalıştır")
                }
            }
            OutlinedButton(onClick = onEdit, modifier = Modifier.testTag("edit_macro_${macro.id}")) {
                Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onClone) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "Makroyu kopyala", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onShare) {
                Icon(Icons.Rounded.Share, contentDescription = "JSON olarak paylaş", tint = TealBright, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDelete, modifier = Modifier.testTag("delete_macro_${macro.id}")) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Makroyu sil", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(19.dp))
            }
        }
    }
}
