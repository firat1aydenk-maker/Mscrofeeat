package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SyntaxComment
import com.example.ui.theme.SyntaxFunction
import com.example.ui.theme.SyntaxKeyword
import com.example.ui.theme.SyntaxNumber
import com.example.ui.theme.SyntaxString

@Composable
fun ObsidianCard(
    modifier: Modifier = Modifier,
    borderColor: Color = MaterialTheme.colorScheme.outline,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    val clickModifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    Surface(
        modifier = modifier
            .clip(shape)
            .then(clickModifier),
        shape = shape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            content = content
        )
    }
}

@Composable
fun StatusPill(
    label: String,
    dotColor: Color,
    modifier: Modifier = Modifier,
    pulsing: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val alpha = if (pulsing) {
        val transition = rememberInfiniteTransition(label = "pulse")
        val anim by transition.animateFloat(
            initialValue = 0.4f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
            label = "dotAlpha"
        )
        anim
    } else 1f

    val shape = RoundedCornerShape(100.dp)
    val interactive = if (onClick != null) {
        Modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
    } else Modifier

    Row(
        modifier = modifier
            .then(interactive)
            .clip(shape)
            .background(dotColor.copy(alpha = 0.14f))
            .border(1.dp, dotColor.copy(alpha = 0.35f), shape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .alpha(alpha)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = dotColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun FloatingHudBadge(
    macroName: String,
    cps: Int,
    maxCps: Int,
    opacity: Float,
    onStopClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .alpha(opacity.coerceIn(0.4f, 1f))
            .testTag("floating_hud_badge"),
        shape = RoundedCornerShape(100.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusPill(
                label = "$cps/$maxCps CPS",
                dotColor = EmeraldBright,
                pulsing = true
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = macroName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            IconButton(
                onClick = onStopClick,
                modifier = Modifier.testTag("hud_stop_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Stop,
                    contentDescription = "Makroyu durdur",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

fun highlightLuaCode(code: String): AnnotatedString {
    val keywords = setOf(
        "local", "function", "end", "if", "then", "else", "elseif", "for",
        "in", "do", "while", "repeat", "until", "return", "break", "nil",
        "true", "false", "and", "or", "not", "ipairs", "pairs"
    )
    val apiPrefixes = setOf("Touch", "Color", "Image", "OCR", "KV", "Macro", "Log", "Request", "wait")

    return buildAnnotatedString {
        append(code)
        // Strings
        Regex("\"([^\"\\\\]|\\\\.)*\"").findAll(code).forEach {
            addStyle(SpanStyle(color = SyntaxString, fontFamily = JetBrainsMonoFamily), it.range.first, it.range.last + 1)
        }
        // Numbers
        Regex("\\b\\d+(\\.\\d+)?\\b").findAll(code).forEach {
            addStyle(SpanStyle(color = SyntaxNumber, fontFamily = JetBrainsMonoFamily), it.range.first, it.range.last + 1)
        }
        // Keywords & API names
        Regex("\\b[A-Za-z_][A-Za-z0-9_]*\\b").findAll(code).forEach {
            val token = it.value
            when {
                token in keywords -> addStyle(
                    SpanStyle(color = SyntaxKeyword, fontFamily = JetBrainsMonoFamily),
                    it.range.first, it.range.last + 1
                )
                token in apiPrefixes -> addStyle(
                    SpanStyle(color = SyntaxFunction, fontFamily = JetBrainsMonoFamily),
                    it.range.first, it.range.last + 1
                )
            }
        }
        // Comments always win
        code.lineSequence().fold(0) { offset, line ->
            val commentStart = line.indexOf("--")
            if (commentStart >= 0) {
                addStyle(
                    SpanStyle(color = SyntaxComment, fontFamily = JetBrainsMonoFamily),
                    offset + commentStart,
                    offset + line.length
                )
            }
            offset + line.length + 1
        }
    }
}
