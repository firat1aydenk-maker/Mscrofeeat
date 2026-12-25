package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.LiveTv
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.VisualTemplateEntity
import com.example.ui.VisionLabState
import com.example.ui.components.ObsidianCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.RoseError
import com.example.ui.theme.TealBright
import java.io.File

@Composable
fun VisionLabScreen(
    visionState: VisionLabState,
    templates: List<VisualTemplateEntity>,
    onLoadTestFrame: (Uri) -> Unit,
    onLoadLiveCapture: () -> Unit,
    onAddTemplate: (Uri, String, Float) -> Unit,
    onCropTemplate: (Float, Float, Float, Float, String, Float) -> Unit,
    onApplyRoi: (Float, Float, Float, Float) -> Unit,
    onTestHpBar: (Float, Float, Float, String) -> Unit,
    onUpdateTemplateScore: (VisualTemplateEntity, Float) -> Unit,
    onSelectTemplate: (String) -> Unit,
    onDeleteTemplate: (String) -> Unit,
    onUpdateOcrKeyword: (String) -> Unit,
    onSamplePixel: (Float, Float) -> Unit,
    onRunOcrTest: () -> Unit,
    onRunTemplateTest: () -> Unit
) {
    var pendingTemplateUri by remember { mutableStateOf<Uri?>(null) }
    var newTemplateName by remember { mutableStateOf("") }
    var newTemplateScore by remember { mutableFloatStateOf(0.82f) }
    var toolMode by remember { mutableIntStateOf(0) } // 0=Piksel, 1=Şablon Kırp, 2=ROI Seç, 3=HP Bar

    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragEnd by remember { mutableStateOf<Offset?>(null) }
    var showCropDialog by remember { mutableStateOf(false) }

    val framePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) onLoadTestFrame(uri) }

    val templatePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pendingTemplateUri = uri
            newTemplateName = "metin_tasi_${templates.size + 1}"
        }
    }

    val toolModes = listOf("Piksel", "Şablon Kırp", "ROI Seç", "HP Bar %")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Görsel, Kırpıcı & OCR Lab",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "Kare üzerinde sürükleyerek doğrudan şablon kırp, ROI bölgesi tanımla veya HP bar % ölç",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Interactive Canvas Card
        item {
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = visionState.sourceLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = TealBright,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(onClick = onLoadLiveCapture) {
                        Icon(Icons.Rounded.LiveTv, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Canlı")
                    }
                    OutlinedButton(
                        onClick = { framePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.testTag("vision_load_frame_button")
                    ) {
                        Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Kare Seç")
                    }
                }
                Spacer(Modifier.height(8.dp))

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(toolModes.indices.toList()) { idx ->
                        FilterChip(
                            selected = toolMode == idx,
                            onClick = {
                                toolMode = idx
                                dragStart = null
                                dragEnd = null
                            },
                            label = { Text(toolModes[idx], style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("vision_mode_$idx")
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))

                val bmp = visionState.sourceBitmap
                if (bmp != null) {
                    val imgBmp = remember(bmp) { bmp.asImageBitmap() }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat())
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                            .pointerInput(bmp, toolMode) {
                                if (toolMode == 0) {
                                    detectTapGestures { offset ->
                                        onSamplePixel(offset.x / size.width.toFloat(), offset.y / size.height.toFloat())
                                    }
                                } else {
                                    detectDragGestures(
                                        onDragStart = { start ->
                                            dragStart = Offset(start.x / size.width, start.y / size.height)
                                            dragEnd = dragStart
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            dragEnd = Offset(
                                                (change.position.x / size.width).coerceIn(0f, 1f),
                                                (change.position.y / size.height).coerceIn(0f, 1f)
                                            )
                                        },
                                        onDragEnd = {
                                            val s = dragStart
                                            val e = dragEnd
                                            if (s != null && e != null) {
                                                when (toolMode) {
                                                    1 -> {
                                                        newTemplateName = "kirpma_${templates.size + 1}"
                                                        showCropDialog = true
                                                    }
                                                    2 -> onApplyRoi(s.x, s.y, e.x, e.y)
                                                    3 -> onTestHpBar(minOf(s.x, e.x), (s.y + e.y) / 2f, maxOf(s.x, e.x), "#DC2626")
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                    ) {
                        Image(
                            bitmap = imgBmp,
                            contentDescription = "Dokun veya sürükle",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize()
                        )
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val sx = size.width / bmp.width.toFloat()
                            val sy = size.height / bmp.height.toFloat()

                            visionState.ocrHits.forEach { hit ->
                                drawRect(
                                    color = TealBright,
                                    topLeft = Offset(hit.left * sx, hit.top * sy),
                                    size = Size((hit.right - hit.left) * sx, (hit.bottom - hit.top) * sy),
                                    style = Stroke(width = 2.dp.toPx())
                                )
                            }
                            visionState.lastMatchResult?.let { match ->
                                val boxColor = if (match.found) EmeraldBright else RoseError
                                drawRect(
                                    color = boxColor,
                                    topLeft = Offset((match.x - match.width / 2f) * sx, (match.y - match.height / 2f) * sy),
                                    size = Size(match.width * sx, match.height * sy),
                                    style = Stroke(width = 3.dp.toPx())
                                )
                            }
                            visionState.sampledPixel?.let { px ->
                                drawCircle(color = AmberWarning, radius = 8.dp.toPx(), center = Offset(px.x * sx, px.y * sy), style = Stroke(2.dp.toPx()))
                            }
                            val ds = dragStart
                            val de = dragEnd
                            if (ds != null && de != null) {
                                val boxColor = when (toolMode) {
                                    1 -> EmeraldBright
                                    2 -> AmberWarning
                                    else -> RoseError
                                }
                                if (toolMode == 3) {
                                    val y = ((ds.y + de.y) / 2f) * size.height
                                    drawLine(boxColor, Offset(ds.x * size.width, y), Offset(de.x * size.width, y), strokeWidth = 4.dp.toPx())
                                } else {
                                    val left = minOf(ds.x, de.x) * size.width
                                    val top = minOf(ds.y, de.y) * size.height
                                    val w = kotlin.math.abs(de.x - ds.x) * size.width
                                    val h = kotlin.math.abs(de.y - ds.y) * size.height
                                    drawRect(boxColor.copy(alpha = 0.22f), Offset(left, top), Size(w, h))
                                    drawRect(boxColor, Offset(left, top), Size(w, h), style = Stroke(2.5.dp.toPx()))
                                }
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(170.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.background)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.CenterFocusStrong, contentDescription = null, tint = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.size(36.dp))
                            Text("Test karesi seçin veya Canlı yakalamadan alın", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    visionState.sampledPixel?.let { px ->
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(px.r, px.g, px.b))
                                .border(1.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                        )
                        Icon(Icons.Rounded.Colorize, contentDescription = null, tint = AmberWarning, modifier = Modifier.size(15.dp))
                        Text("(${px.x},${px.y}) ${px.hex}", style = MaterialTheme.typography.labelSmall)
                    }
                    visionState.barPercentSample?.let { pct ->
                        StatusPill(label = "HP Bar: %${"%.0f".format(pct)}", dotColor = RoseError)
                    }
                }

                if (!visionState.statusMessage.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(visionState.statusMessage, style = MaterialTheme.typography.labelSmall, color = EmeraldBright)
                }
            }
        }

        // OCR & Template Match Actions
        item {
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = visionState.ocrKeyword,
                    onValueChange = onUpdateOcrKeyword,
                    label = { Text("Aranacak OCR Hedef Metni") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onRunOcrTest,
                        enabled = !visionState.isBusy,
                        modifier = Modifier.weight(1f).testTag("run_ocr_test_button")
                    ) {
                        if (visionState.isBusy) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Rounded.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("OCR Tara")
                    }
                    OutlinedButton(
                        onClick = onRunTemplateTest,
                        enabled = !visionState.isBusy,
                        modifier = Modifier.weight(1f).testTag("run_template_test_button")
                    ) {
                        Icon(Icons.Rounded.ImageSearch, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("mScore Tara")
                    }
                }
                if (visionState.ocrHits.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text("OCR Çıktısı (${visionState.ocrHits.size} satır)", style = MaterialTheme.typography.labelMedium, color = TealBright)
                    Spacer(Modifier.height(4.dp))
                    visionState.ocrHits.take(6).forEach { hit ->
                        Text("• \"${hit.text}\" -> (${hit.centerX}, ${hit.centerY})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Görsel Şablonlar (${templates.size})", style = MaterialTheme.typography.titleLarge)
                OutlinedButton(
                    onClick = { templatePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.testTag("add_template_button")
                ) {
                    Icon(Icons.Rounded.Crop, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Galeriden Ekle")
                }
            }
        }

        items(templates, key = { it.id }) { tpl ->
            val isSelected = tpl.id == visionState.selectedTemplateId
            ObsidianCard(
                borderColor = if (isSelected) EmeraldBright else MaterialTheme.colorScheme.outline,
                onClick = { onSelectTemplate(tpl.id) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AsyncImage(
                        model = File(tpl.imagePath),
                        contentDescription = tpl.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(10.dp))
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tpl.name, style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusPill(label = "mScore >= ${"%.2f".format(tpl.minScore)}", dotColor = if (isSelected) EmeraldBright else AmberWarning)
                            if (tpl.roiWidth > 0) {
                                StatusPill(label = "ROI ${tpl.roiWidth}x${tpl.roiHeight}", dotColor = TealBright)
                            }
                        }
                    }
                    IconButton(onClick = { onDeleteTemplate(tpl.id) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Şablonu sil", tint = RoseError, modifier = Modifier.size(20.dp))
                    }
                }
                Slider(value = tpl.minScore, onValueChange = { onUpdateTemplateScore(tpl, it) }, valueRange = 0.50f..0.99f)
            }
        }
    }

    if (showCropDialog && dragStart != null && dragEnd != null) {
        AlertDialog(
            onDismissRequest = { showCropDialog = false },
            title = { Text("Kırpılan Şablonu Kaydet") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = newTemplateName, onValueChange = { newTemplateName = it }, label = { Text("Şablon Adı") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("mScore Eşiği: ${"%.2f".format(newTemplateScore)}")
                    Slider(value = newTemplateScore, onValueChange = { newTemplateScore = it }, valueRange = 0.50f..0.99f)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val s = dragStart!!
                    val e = dragEnd!!
                    onCropTemplate(s.x, s.y, e.x, e.y, newTemplateName, newTemplateScore)
                    showCropDialog = false
                }) { Text("Kırp & Kaydet") }
            },
            dismissButton = { TextButton(onClick = { showCropDialog = false }) { Text("İptal") } }
        )
    }

    if (pendingTemplateUri != null) {
        AlertDialog(
            onDismissRequest = { pendingTemplateUri = null },
            title = { Text("Şablon Kaydet") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = newTemplateName, onValueChange = { newTemplateName = it }, label = { Text("Şablon Adı") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("Minimum Eşleşme (mScore): ${"%.2f".format(newTemplateScore)}")
                    Slider(value = newTemplateScore, onValueChange = { newTemplateScore = it }, valueRange = 0.50f..0.99f)
                }
            },
            confirmButton = {
                Button(onClick = {
                    pendingTemplateUri?.let { onAddTemplate(it, newTemplateName, newTemplateScore) }
                    pendingTemplateUri = null
                }) { Text("Kaydet") }
            },
            dismissButton = { TextButton(onClick = { pendingTemplateUri = null }) { Text("İptal") } }
        )
    }
}
