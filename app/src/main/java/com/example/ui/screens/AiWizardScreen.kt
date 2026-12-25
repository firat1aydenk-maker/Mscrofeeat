package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.ai.AiGeneratedPlan
import com.example.ai.AiMissingRequest
import com.example.ai.AiWizardSchema
import com.example.ai.ModelHealthStatus
import com.example.ai.RouterState
import com.example.data.local.AiSessionMessageEntity
import com.example.ui.AiUiState
import com.example.ui.components.ObsidianCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.RoseError
import com.example.ui.theme.TealBright
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiWizardScreen(
    messages: List<AiSessionMessageEntity>,
    aiUiState: AiUiState,
    routerState: RouterState,
    pendingImageUri: Uri?,
    pendingImageTag: String?,
    onAttachImage: (Uri?, String?) -> Unit,
    onSendPrompt: (String) -> Unit,
    onApplyPlan: (AiGeneratedPlan) -> Unit,
    onOpenModelPanel: () -> Unit,
    onResetChat: () -> Unit,
    onClearError: () -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    var targetTagForPicker by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onAttachImage(uri, targetTagForPicker)
            if (!targetTagForPicker.isNullOrBlank() && inputText.isBlank()) {
                inputText = "İstediğin '$targetTagForPicker' ekran görüntüsünü ekledim, devam et."
            }
        }
        targetTagForPicker = null
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    val quickPrompts = listOf(
        "Saat 20:00-22:00 Buz Metin ve Kamış Metni kes, uzaktakilere tıkla",
        "Oto saldırı uzaktakileri seçmiyor, OCR stratejisi kur",
        "Benden hangi ekran görüntüleri lazım?"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 8.dp)
    ) {
        // Top Header with Active Sticky Model Chip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "AI Otomasyon Sihirbazı",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                val activeEntry = routerState.models.firstOrNull { it.spec.id == routerState.activeModelId }
                val badgeColor = when (activeEntry?.status) {
                    ModelHealthStatus.COOLDOWN -> AmberWarning
                    ModelHealthStatus.ERROR -> RoseError
                    else -> EmeraldBright
                }
                Spacer(Modifier.height(4.dp))
                StatusPill(
                    label = "Aktif: ${routerState.activeModelId}" +
                        if (routerState.totalFailovers > 0) " (${routerState.totalFailovers} geçiş)" else "",
                    dotColor = badgeColor,
                    pulsing = routerState.isRouting,
                    onClick = onOpenModelPanel,
                    modifier = Modifier.testTag("ai_active_model_chip")
                )
            }
            IconButton(
                onClick = onResetChat,
                modifier = Modifier.testTag("ai_reset_chat_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Sohbeti sıfırla",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        // Live Model Rotation / Failover Banner
        AnimatedVisibility(visible = !routerState.activeSwitchBanner.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(AmberWarning.copy(alpha = 0.14f))
                    .border(1.dp, AmberWarning.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                    .clickable { onOpenModelPanel() }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.SwapHoriz, contentDescription = null, tint = AmberWarning, modifier = Modifier.size(18.dp))
                Text(
                    text = routerState.activeSwitchBanner.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = AmberWarning,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Quick Prompt Chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(quickPrompts) { chip ->
                SuggestionChip(
                    onClick = { inputText = chip },
                    label = { Text(chip, style = MaterialTheme.typography.bodySmall, maxLines = 1) }
                )
            }
        }

        // Chat Feed
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                if (msg.role == "USER") {
                    UserBubble(msg)
                } else {
                    ModelBubble(
                        msg = msg,
                        onUploadMissingPhoto = { req ->
                            targetTagForPicker = req.suggestedTag.ifBlank { "hedef_sablon" }
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onReplyMissingInfo = { req ->
                            inputText = "${req.title}: "
                        },
                        onApplyPlan = onApplyPlan
                    )
                }
            }

            if (aiUiState is AiUiState.Loading) {
                item {
                    ObsidianCard(
                        borderColor = TealBright.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = EmeraldBright
                            )
                            Text(
                                text = aiUiState.statusText,
                                style = MaterialTheme.typography.bodySmall,
                                color = TealBright
                            )
                        }
                    }
                }
            }

            if (aiUiState is AiUiState.Error) {
                item {
                    ObsidianCard(
                        borderColor = RoseError,
                        containerColor = RoseError.copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = RoseError)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "AI İsteği Başarısız",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = RoseError
                                )
                                Text(
                                    text = aiUiState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            }
                            TextButton(onClick = onClearError) { Text("Kapat") }
                        }
                    }
                }
            }
        }

        // Attached Screenshot Preview
        AnimatedVisibility(visible = pendingImageUri != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianSurfaceHigh)
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AsyncImage(
                    model = pendingImageUri,
                    contentDescription = "Eklenen oyun ekran görüntüsü",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pendingImageTag ?: "Oyun ekran görüntüsü",
                        style = MaterialTheme.typography.titleSmall,
                        color = EmeraldBright
                    )
                    Text(
                        text = "Gönderilince şablon olarak kaydedilir ve Gemini ile analiz edilir",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { onAttachImage(null, null) }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Görseli kaldır", modifier = Modifier.size(18.dp))
                }
            }
        }

        // Composer Row
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = {
                        targetTagForPicker = null
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.testTag("ai_attach_photo_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddPhotoAlternate,
                        contentDescription = "Ekran görüntüsü ekle",
                        tint = TealBright,
                        modifier = Modifier.size(24.dp)
                    )
                }
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = {
                        Text(
                            "Etkinlik saatini ve hedefleri yaz...",
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    maxLines = 3,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_prompt_input")
                )
                IconButton(
                    onClick = {
                        if (aiUiState !is AiUiState.Loading) {
                            val toSend = inputText
                            inputText = ""
                            onSendPrompt(toSend)
                        }
                    },
                    enabled = aiUiState !is AiUiState.Loading && (inputText.isNotBlank() || pendingImageUri != null),
                    modifier = Modifier.testTag("ai_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Gönder",
                        tint = if (aiUiState !is AiUiState.Loading) EmeraldBright else MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun UserBubble(msg: AiSessionMessageEntity) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(16.dp, 4.dp, 16.dp, 16.dp),
            modifier = Modifier.fillMaxWidth(0.86f)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!msg.imagePath.isNullOrBlank() && File(msg.imagePath).exists()) {
                    AsyncImage(
                        model = File(msg.imagePath),
                        contentDescription = msg.imageLabel ?: "Kullanıcı ekran görüntüsü",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                }
                Text(
                    text = msg.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelBubble(
    msg: AiSessionMessageEntity,
    onUploadMissingPhoto: (AiMissingRequest) -> Unit,
    onReplyMissingInfo: (AiMissingRequest) -> Unit,
    onApplyPlan: (AiGeneratedPlan) -> Unit
) {
    val detected = remember(msg.detectedElementsJson) { AiWizardSchema.decodeDetected(msg.detectedElementsJson) }
    val missing = remember(msg.missingRequestsJson) { AiWizardSchema.decodeMissing(msg.missingRequestsJson) }
    val plan = remember(msg.generatedPlanJson) { AiWizardSchema.decodePlan(msg.generatedPlanJson) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ObsidianCard(
            borderColor = TealBright.copy(alpha = 0.35f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = EmeraldBright, modifier = Modifier.size(16.dp))
                Text(
                    text = "Macro Harler AI" + (msg.modelUsed?.let { " · $it" } ?: "") +
                        (if (msg.latencyMs > 0) " · ${msg.latencyMs}ms" else ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = TealBright
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = msg.text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground
            )

            if (detected.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "TESPİT EDİLEN OYUN ELEMANLARI",
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldBright
                )
                Spacer(Modifier.height(4.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    detected.forEach { elem ->
                        StatusPill(
                            label = "${elem.label} (${elem.hintX},${elem.hintY})",
                            dotColor = TealBright
                        )
                    }
                }
            }
        }

        // Interactive Missing Photo / Info Cards
        missing.forEach { req ->
            ObsidianCard(
                borderColor = AmberWarning.copy(alpha = 0.5f),
                containerColor = AmberWarning.copy(alpha = 0.08f),
                onClick = {
                    if (req.type == "PHOTO") onUploadMissingPhoto(req) else onReplyMissingInfo(req)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (req.type == "PHOTO") Icons.Rounded.PhotoCamera else Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = AmberWarning,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = req.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = AmberWarning
                        )
                        Text(
                            text = req.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = if (req.type == "PHOTO") "YÜKLE" else "YAZ",
                        style = MaterialTheme.typography.labelMedium,
                        color = AmberWarning
                    )
                }
            }
        }

        // Generated Automation Plan Card
        if (plan != null) {
            ObsidianCard(
                borderColor = EmeraldBright,
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = EmeraldBright, modifier = Modifier.size(20.dp))
                    Text(
                        text = "Otomasyon Planı Hazır: ${plan.macroName}",
                        style = MaterialTheme.typography.titleSmall,
                        color = EmeraldBright
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Takvim: ${plan.eventName} (${plan.startTime}–${plan.endTime})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (plan.targetKeywords.isNotEmpty()) {
                    Text(
                        text = "Hedefler: ${plan.targetKeywords.joinToString(", ")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TealBright
                    )
                }
                Spacer(Modifier.height(6.dp))
                plan.summaryBullets.take(4).forEach { bullet ->
                    Text(
                        text = "• $bullet",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { onApplyPlan(plan) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("apply_ai_plan_button")
                ) {
                    Text("Makro + Zamanlayıcı Olarak Kaydet ve Stüdyoda Aç")
                }
            }
        }
    }
}
