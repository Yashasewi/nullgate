package dev.nullgate.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

/**
 * Tactile Duolingo-grade card with `20.dp` rounded corners, crisp `2.dp` border,
 * and a zero-overhead `4.dp` solid bottom 3D lip (no expensive blur shadows).
 */
@Composable
fun DuoCard(
    modifier: Modifier = Modifier,
    containerColor: Color? = null,
    borderColor: Color? = null,
    lipColor: Color? = null,
    cornerRadius: Dp = 20.dp,
    lipHeight: Dp = 4.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = NullgateTheme.colors
    val face = containerColor ?: colors.surfaceBase
    val border = borderColor ?: colors.hairline
    val lip = lipColor ?: colors.cardLip
    val shape = RoundedCornerShape(cornerRadius)

    val clickableMod = if (onClick != null) {
        Modifier.clickable(onClick = onClick)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(lip)
            .padding(bottom = lipHeight)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(face)
                .border(2.dp, border, shape)
                .then(clickableMod)
                .padding(contentPadding),
            content = content
        )
    }
}

/**
 * Signature Duolingo chunky 3D push button:
 * Translates physically into its darker bottom lip on press with subtle haptic detent
 * and a crisp `3.dp` top specular gloss highlight capsule on colored faces.
 */
@Composable
fun DuoPushButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    faceColor: Color? = null,
    lipColor: Color? = null,
    borderColor: Color? = null,
    textColor: Color = Color.White,
    showGloss: Boolean = true,
    cornerRadius: Dp = 16.dp,
    lipHeight: Dp = 4.dp,
    height: Dp = 46.dp,
    horizontalPadding: Dp = 14.dp,
    textStyle: TextStyle = NullgateTextStyles.DuoButton,
    leadingContent: (@Composable RowScope.() -> Unit)? = null
) {
    val colors = NullgateTheme.colors
    val face = faceColor ?: colors.gateActive
    val lip = lipColor ?: colors.gateActiveLip
    val shape = RoundedCornerShape(cornerRadius)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    val topOffset = if (pressed) lipHeight else 0.dp
    val bottomLip = if (pressed) 0.dp else lipHeight

    Box(
        modifier = modifier
            .height(height)
            .padding(top = topOffset)
            .clip(shape)
            .background(lip)
            .padding(bottom = bottomLip)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            ),
        propagateMinConstraints = true
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .clip(shape)
                .background(face)
                .then(
                    if (borderColor != null) Modifier.border(2.dp, borderColor, shape)
                    else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            // Subtle Duolingo specular top gloss capsule on vibrant buttons
            if (showGloss) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.25f))
                    )
                }
            }

            Row(
                modifier = Modifier.padding(horizontal = horizontalPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (leadingContent != null) {
                    leadingContent()
                }
                if (text.isNotEmpty()) {
                    Text(
                        text = text.uppercase(),
                        style = textStyle,
                        color = textColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Iconic Duolingo `16.dp` glossy pill progress bar with inner top specular highlight stripe.
 */
@Composable
fun DuoGlossyProgressBar(
    progress: Float,
    fillColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 16.dp,
    trackColor: Color? = null
) {
    val colors = NullgateTheme.colors
    val clamped = progress.coerceIn(0.06f, 1f)
    val track = trackColor ?: colors.surfaceSubtle

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(track)
            .border(1.5.dp, colors.hairline.copy(alpha = 0.7f), CircleShape)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(clamped)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(fillColor)
        ) {
            // Duolingo signature glossy inner highlight capsule
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 7.dp, vertical = 3.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.30f))
            )
        }
    }
}
