package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ExecutionLogEntity
import com.example.data.local.MacroEntity
import com.example.domain.BlockType
import com.example.domain.MacroBlock
import com.example.domain.MacroBlockCompiler
import com.example.engine.PolicyViolation
import com.example.service.RuntimeSnapshot
import com.example.ui.components.ObsidianCard
import com.example.ui.components.StatusPill
import com.example.ui.components.highlightLuaCode
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CodeTextStyle
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RoseError
import com.example.ui.theme.TealBright
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StudioScreen(
    macros: List<MacroEntity>,
    selectedMacroId: String?,
    violations: List<PolicyViolation>,
    logs: List<ExecutionLogEntity>,
    runtime: RuntimeSnapshot,
    onSelectMacro: (String) -> Unit,
    onLuaChanged: (String) -> Unit,
    onSaveMacro: (MacroEntity) -> Unit,
    onRunMacro: (MacroEntity) -> Unit,
    onTogglePause: () -> Unit,
    onStopMacro: () -> Unit,
    onClearLogs: () -> Unit
) {
    val activeMacro = macros.firstOrNull { it.id == selectedMacroId } ?: macros.firstOrNull()
    var activeTab by remember { mutableIntStateOf(1) } // 0=Blok, 1=Lua, 2=Konsol
    var luaBuffer by remember(activeMacro?.id) { mutableStateOf(activeMacro?.luaCode.orEmpty()) }
    var blocksBuffer by remember(activeMacro?.id) {
        mutableStateOf(MacroBlockCompiler.fromJson(activeMacro?.blocksJson.orEmpty()))
    }
    var showAddBlockDialog by remember { mutableStateOf(false) }

    LaunchedEffect(activeMacro?.luaCode) {
        if (activeMacro != null && luaBuffer.isEmpty()) {
            luaBuffer = activeMacro.luaCode
        }
    }

    if (activeMacro == null) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Henüz makro yok. Panelden veya AI Sihirbazından oluşturun.")
        }
        return
    }

    val isRunningThis = runtime.isRunning && runtime.activeMacroId == activeMacro.id

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 8.dp)
    ) {
        // Macro Selector Chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(macros, key = { it.id }) { m ->
                FilterChip(
                    selected = m.id == activeMacro.id,
                    onClick = { onSelectMacro(m.id) },
                    label = { Text(m.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
        }

        // Action Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isRunningThis) {
                OutlinedButton(onClick = onTogglePause) {
                    Text(if (runtime.isPaused) "Devam" else "Duraklat")
                }
                Button(
                    onClick = onStopMacro,
                    colors = ButtonDefaults.buttonColors(containerColor = RoseError),
                    modifier = Modifier.testTag("studio_stop_button")
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Durdur")
                }
            } else {
                Button(
                    onClick = {
                        val updated = activeMacro.copy(
                            blocksJson = MacroBlockCompiler.toJson(blocksBuffer),
                            luaCode = luaBuffer
                        )
                        onSaveMacro(updated)
                        onRunMacro(updated)
                    },
                    modifier = Modifier.testTag("studio_run_button")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Çalıştır")
                }
            }
            OutlinedButton(
                onClick = {
                    onSaveMacro(
                        activeMacro.copy(
                            blocksJson = MacroBlockCompiler.toJson(blocksBuffer),
                            luaCode = luaBuffer
                        )
                    )
                },
                modifier = Modifier.testTag("studio_save_button")
            ) {
                Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Kaydet")
            }
            Spacer(Modifier.weight(1f))
            StatusPill(
                label = if (violations.isEmpty()) "TEMİZ" else "${violations.size} ENGEL",
                dotColor = if (violations.isEmpty()) EmeraldBright else RoseError
            )
        }

        // Mode Tabs: Blok / Lua / Konsol
        val tabs = listOf("Bloklar", "Lua 5.2", "Konsol")
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            tabs.forEachIndexed { idx, label ->
                SegmentedButton(
                    selected = activeTab == idx,
                    onClick = { activeTab = idx },
                    shape = SegmentedButtonDefaults.itemShape(idx, tabs.size),
                    label = { Text(label) }
                )
            }
        }

        when (activeTab) {
            0 -> {
                // Visual No-Code Blocks Tab
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showAddBlockDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("add_block_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Blok Ekle")
                            }
                            Button(
                                onClick = {
                                    luaBuffer = MacroBlockCompiler.compileToLua(activeMacro.name, blocksBuffer)
                                    onLuaChanged(luaBuffer)
                                    activeTab = 1
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("compile_blocks_button")
                            ) {
                                Text("Lua'ya Derle")
                            }
                        }
                    }

                    itemsIndexed(blocksBuffer, key = { _, b -> b.id }) { idx, block ->
                        ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                StatusPill(label = block.type.badge, dotColor = TealBright)
                                Text(
                                    text = block.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        if (idx > 0) {
                                            blocksBuffer = blocksBuffer.toMutableList().apply {
                                                val tmp = removeAt(idx)
                                                add(idx - 1, tmp)
                                            }
                                        }
                                    }
                                ) { Icon(Icons.Rounded.ArrowUpward, contentDescription = "Yukarı taşı", modifier = Modifier.size(18.dp)) }
                                IconButton(
                                    onClick = {
                                        if (idx < blocksBuffer.lastIndex) {
                                            blocksBuffer = blocksBuffer.toMutableList().apply {
                                                val tmp = removeAt(idx)
                                                add(idx + 1, tmp)
                                            }
                                        }
                                    }
                                ) { Icon(Icons.Rounded.ArrowDownward, contentDescription = "Aşağı taşı", modifier = Modifier.size(18.dp)) }
                                IconButton(
                                    onClick = {
                                        blocksBuffer = blocksBuffer.filterNot { it.id == block.id }
                                    }
                                ) { Icon(Icons.Rounded.DeleteOutline, contentDescription = "Bloğu sil", tint = RoseError, modifier = Modifier.size(18.dp)) }
                            }
                            if (block.param1.isNotBlank() || block.param2.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = listOf(block.param1, block.param2, block.param3)
                                        .filter { it.isNotBlank() }
                                        .joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            1 -> {
                // Lua 5.2 Code Editor + Syntax Preview
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    val snippets = listOf(
                        "OCR.findAny" to "\nlocal hit = OCR.findAny({ \"Buz Metin\", \"Kamış Metni\" })\nif hit ~= nil then Touch.tap(hit.x, hit.y, 4) end",
                        "OCR.findAll" to "\nlocal list = OCR.findAll(\"Buz Metin\")\nLog.info(\"Bulunan: \" .. #list)",
                        "HP Bar %" to "\nlocal hp = Vision.barPercent(60, 72, 320, 72, \"#DC2626\", 75)\nLog.info(\"HP=%\" .. string.format(\"%.0f\", hp))",
                        "Anti-Stuck" to "\nif not Vision.screenChanged(0.025) then Log.warn(\"Takılma algılandı!\") end",
                        "Image.waitFor" to "\nlocal m = Image.waitFor(\"metin_tasi\", 0.80, 5000)\nif m ~= nil then Touch.tap(m.x, m.y, 4) end",
                        "Saat Kontrol" to "\nif Device.inTimeWindow(\"20:00\", \"22:00\") then Log.info(\"Etkinlik açık\") end",
                        "Bildirim" to "\nDevice.notify(\"Macro Harler\", \"Hedef bulundu!\")",
                        "wait(500)" to "\nwait(500)",
                        "Color.match" to "\nif Color.match(140, 72, \"#DC2626\", 45) then Log.info(\"HP dolu\") end",
                        "KV.set" to "\nKV.set(\"state\", \"ok\")",
                        "Macro.run" to "\nMacro.run(\"tpl_skill_rotation\", { mode = \"fast\" })",
                        "Request.get" to "\nlocal body = Request.get(\"http://127.0.0.1\")"
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(bottom = 6.dp)
                    ) {
                        items(snippets) { (label, code) ->
                            AssistChip(
                                onClick = {
                                    luaBuffer += code
                                    onLuaChanged(luaBuffer)
                                },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }

                    if (violations.isNotEmpty()) {
                        ObsidianCard(
                            borderColor = RoseError,
                            containerColor = RoseError.copy(alpha = 0.12f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.Shield, contentDescription = null, tint = RoseError, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "ScriptPolicyGuard: Satır ${violations.first().lineNumber} — ${violations.first().detail}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = RoseError
                                )
                            }
                        }
                    }

                    // Editor area
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(ObsidianBg)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    ) {
                        val lineCount = luaBuffer.lines().size.coerceAtLeast(1)
                        val lineNumbers = (1..lineCount).joinToString("\n")
                        Text(
                            text = lineNumbers,
                            style = CodeTextStyle.copy(color = MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.padding(end = 10.dp)
                        )
                        BasicTextField(
                            value = luaBuffer,
                            onValueChange = {
                                luaBuffer = it
                                onLuaChanged(it)
                            },
                            textStyle = CodeTextStyle.copy(color = MaterialTheme.colorScheme.onBackground),
                            cursorBrush = SolidColor(EmeraldBright),
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState())
                                .testTag("lua_code_editor"),
                            decorationBox = { inner ->
                                if (luaBuffer.isEmpty()) {
                                    Text("Lua 5.2 kodunu yazın...", style = CodeTextStyle, color = MaterialTheme.colorScheme.outlineVariant)
                                }
                                inner()
                            }
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    // Highlighted quick preview
                    Text(
                        text = highlightLuaCode(luaBuffer.lines().take(4).joinToString("\n")),
                        style = CodeTextStyle,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(8.dp)
                    )
                    Spacer(Modifier.height(84.dp))
                }
            }

            2 -> {
                // Live Timestamped Console
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Canlı Olay Akışı (${logs.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = onClearLogs) { Text("Temizle") }
                    }
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(logs, key = { it.id }) { log ->
                            val timeStr = remember(log.timestamp) {
                                SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(log.timestamp))
                            }
                            val color = when (log.level) {
                                "MATCH", "OCR", "AI" -> TealBright
                                "WARN", "SCHEDULE" -> AmberWarning
                                "ERROR", "RATE_LIMIT", "POLICY_BLOCK" -> RoseError
                                else -> EmeraldBright
                            }
                            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(timeStr, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("[${log.level}]", style = MaterialTheme.typography.labelSmall, color = color)
                                    Text(
                                        text = log.macroId,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = log.message,
                                    style = CodeTextStyle,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddBlockDialog) {
        var selectedType by remember { mutableStateOf(BlockType.OCR_FIND) }
        var p1 by remember { mutableStateOf("Buz Metin") }
        var p2 by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddBlockDialog = false },
            title = { Text("Yeni Görsel Blok Ekle") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(BlockType.entries) { type ->
                            FilterChip(
                                selected = selectedType == type,
                                onClick = {
                                    selectedType = type
                                    p1 = when (type) {
                                        BlockType.OCR_FIND -> "Buz Metin"
                                        BlockType.TEMPLATE_EXISTS -> "metin_tasi"
                                        BlockType.TOUCH_TAP -> "540"
                                        BlockType.ASYNC_WAIT -> "750"
                                        BlockType.PIXEL_CHECK -> "140"
                                        BlockType.KV_SET -> "state"
                                        BlockType.SCHEDULE_GUARD -> "20:00"
                                        BlockType.MACRO_RUN -> "tpl_skill_rotation"
                                        BlockType.LOG_MESSAGE -> "Hazır"
                                    }
                                    p2 = when (type) {
                                        BlockType.TEMPLATE_EXISTS -> "0.82"
                                        BlockType.TOUCH_TAP -> "960"
                                        BlockType.PIXEL_CHECK -> "72"
                                        BlockType.KV_SET -> "active"
                                        BlockType.SCHEDULE_GUARD -> "22:00"
                                        else -> ""
                                    }
                                },
                                label = { Text(type.badge) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = p1,
                        onValueChange = { p1 = it },
                        label = { Text("Parametre 1") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = p2,
                        onValueChange = { p2 = it },
                        label = { Text("Parametre 2 (Opsiyonel)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    blocksBuffer = blocksBuffer + MacroBlock(
                        type = selectedType,
                        title = selectedType.label,
                        param1 = p1,
                        param2 = p2
                    )
                    showAddBlockDialog = false
                }) { Text("Ekle") }
            },
            dismissButton = {
                TextButton(onClick = { showAddBlockDialog = false }) { Text("İptal") }
            }
        )
    }
}
