package dev.nullgate.app.ui.components

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.nullgate.app.state.GateStatus
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

/**
 * Flat Swiss privacy-vault card (`RoundedCornerShape(18.dp)`, flat surface fill,
 * crisp `1.dp` hairline border, ZERO 3D shadow lips).
 */
@Composable
fun VaultCard(
    modifier: Modifier = Modifier,
    containerColor: Color? = null,
    borderColor: Color? = null,
    borderWidth: Dp = 1.dp,
    cornerRadius: Dp = 18.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = NullgateTheme.colors
    val face = containerColor ?: colors.surfaceCard
    val border = borderColor ?: colors.hairline
    val shape = RoundedCornerShape(cornerRadius)

    val clickableMod = if (onClick != null) {
        Modifier.clickable(onClick = onClick)
    } else {
        Modifier
    }

    Column(
        modifier = modifier
            .clip(shape)
            .background(face)
            .border(borderWidth, border, shape)
            .then(clickableMod)
            .padding(contentPadding),
        content = content
    )
}

/**
 * Clean flat Material 3 Expressive / Proton VPN v6 pill or rounded CTA button.
 * Smooth press feedback + subtle haptic detent, ZERO 3D keycap lip, clean Title Case text.
 */
@Composable
fun VaultButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color? = null,
    borderColor: Color? = null,
    contentColor: Color? = null,
    cornerRadius: Dp = 14.dp,
    height: Dp = 46.dp,
    horizontalPadding: Dp = 14.dp,
    textStyle: TextStyle = NullgateTextStyles.Button,
    leadingContent: (@Composable RowScope.() -> Unit)? = null
) {
    val colors = NullgateTheme.colors
    val face = containerColor ?: colors.vaultViolet
    val textColor = contentColor ?: if (containerColor == null) colors.onVaultViolet else colors.textPrimary
    val shape = RoundedCornerShape(cornerRadius)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    Box(
        modifier = modifier
            .height(height)
            .alpha(if (pressed) 0.84f else 1f)
            .clip(shape)
            .background(face)
            .then(
                if (borderColor != null) Modifier.border(1.dp, borderColor, shape)
                else Modifier
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.padding(horizontal = horizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            if (leadingContent != null) {
                leadingContent()
            }
            if (text.isNotEmpty()) {
                Text(
                    text = text,
                    style = textStyle,
                    color = textColor,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Sleek `6.dp`–`8.dp` hairline-precision flat linear meter (zero cartoon gloss).
 */
@Composable
fun VaultLinearMeter(
    progress: Float,
    fillColor: Color,
    modifier: Modifier = Modifier,
    endColor: Color? = null,
    height: Dp = 6.dp,
    trackColor: Color? = null
) {
    val colors = NullgateTheme.colors
    val clamped = progress.coerceIn(0.03f, 1f)
    val track = trackColor ?: colors.surfaceElevated
    val brush = Brush.horizontalGradient(listOf(fillColor, endColor ?: fillColor))

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(track)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(clamped)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(brush)
        )
    }
}

/**
 * Precision 3-segment stacked linear meter (Blocked · Cached · Forwarded) for NetShield-style card.
 */
@Composable
fun VaultStackedMeter(
    firstFraction: Float,
    secondFraction: Float,
    firstColor: Color,
    secondColor: Color,
    remainderColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp
) {
    val f1 = firstFraction.coerceIn(0f, 1f)
    val f2 = secondFraction.coerceIn(0f, (1f - f1).coerceAtLeast(0f))
    val f3 = (1f - f1 - f2).coerceAtLeast(0f)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(remainderColor),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (f1 > 0.005f) {
            Box(
                modifier = Modifier
                    .weight(f1)
                    .fillMaxHeight()
                    .background(firstColor)
            )
        }
        if (f2 > 0.005f) {
            Box(
                modifier = Modifier
                    .weight(f2)
                    .fillMaxHeight()
                    .background(secondColor)
            )
        }
        if (f3 > 0.005f) {
            Box(
                modifier = Modifier
                    .weight(f3)
                    .fillMaxHeight()
                    .background(remainderColor)
            )
        }
    }
}

enum class ShieldState {
    PROTECTED,
    PAUSED,
    CONFLICT,
    UNPROTECTED
}

fun resolveShieldState(
    gateStatus: GateStatus,
    privateDnsConflict: Boolean,
    upstreamDegraded: Boolean
): ShieldState = when {
    privateDnsConflict || upstreamDegraded -> ShieldState.CONFLICT
    gateStatus == GateStatus.ARMED -> ShieldState.PROTECTED
    gateStatus == GateStatus.PAUSED -> ShieldState.PAUSED
    else -> ShieldState.UNPROTECTED
}

/**
 * Swiss Privacy-Vault Geometric Shield Emblem (pure Compose Canvas, zero face/eyes/mascot).
 * Renders a precision geometric shield with an internal Ø aperture portal inside a calm
 * concentric halo ring.
 */
@Composable
fun ShieldEmblem(
    shieldState: ShieldState,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp
) {
    val colors = NullgateTheme.colors
    val accent = when (shieldState) {
        ShieldState.PROTECTED -> colors.emeraldInk
        ShieldState.PAUSED -> colors.amberInk
        ShieldState.CONFLICT -> colors.amberInk
        ShieldState.UNPROTECTED -> colors.crimsonInk
    }
    val glowFill = when (shieldState) {
        ShieldState.PROTECTED -> colors.emeraldSoft
        ShieldState.PAUSED -> colors.amberSoft
        ShieldState.CONFLICT -> colors.amberSoft
        ShieldState.UNPROTECTED -> colors.crimsonSoft
    }
    val shieldFill = if (colors.isDark) colors.surfaceCard else Color.White

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w * 0.5f
        val cy = h * 0.5f

        // Soft concentric Swiss instrument halo
        drawCircle(
            color = glowFill,
            radius = w * 0.50f,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = accent.copy(alpha = 0.28f),
            radius = w * 0.49f,
            center = Offset(cx, cy),
            style = Stroke(width = 1.dp.toPx())
        )

        // Precision geometric Swiss shield path
        val shield = Path().apply {
            moveTo(cx, h * 0.16f)
            lineTo(w * 0.77f, h * 0.27f)
            lineTo(w * 0.75f, h * 0.53f)
            cubicTo(
                w * 0.73f, h * 0.71f,
                w * 0.62f, h * 0.80f,
                cx, h * 0.855f
            )
            cubicTo(
                w * 0.38f, h * 0.80f,
                w * 0.27f, h * 0.71f,
                w * 0.25f, h * 0.53f
            )
            lineTo(w * 0.23f, h * 0.27f)
            close()
        }
        drawPath(path = shield, color = shieldFill)
        drawPath(
            path = shield,
            color = accent,
            style = Stroke(width = w * 0.036f, join = StrokeJoin.Round)
        )

        // Inner emblem inside the shield
        val sw = w * 0.040f
        when (shieldState) {
            ShieldState.PROTECTED -> {
                // Crisp Nullgate Ø aperture portal
                val r = w * 0.115f
                val ec = Offset(cx, h * 0.505f)
                drawCircle(
                    color = accent,
                    radius = r,
                    center = ec,
                    style = Stroke(width = sw)
                )
                drawLine(
                    color = accent,
                    start = Offset(ec.x - r * 0.92f, ec.y + r * 0.92f),
                    end = Offset(ec.x + r * 0.92f, ec.y - r * 0.92f),
                    strokeWidth = sw,
                    cap = StrokeCap.Round
                )
            }

            ShieldState.PAUSED -> {
                // Clean architectural pause bars
                val barH = h * 0.20f
                val topY = h * 0.41f
                drawLine(
                    color = accent,
                    start = Offset(cx - w * 0.065f, topY),
                    end = Offset(cx - w * 0.065f, topY + barH),
                    strokeWidth = sw * 1.15f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = accent,
                    start = Offset(cx + w * 0.065f, topY),
                    end = Offset(cx + w * 0.065f, topY + barH),
                    strokeWidth = sw * 1.15f,
                    cap = StrokeCap.Round
                )
            }

            ShieldState.CONFLICT -> {
                // Clean alert exclamation
                drawLine(
                    color = accent,
                    start = Offset(cx, h * 0.37f),
                    end = Offset(cx, h * 0.55f),
                    strokeWidth = sw * 1.15f,
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = accent,
                    radius = sw * 0.65f,
                    center = Offset(cx, h * 0.65f)
                )
            }

            ShieldState.UNPROTECTED -> {
                // Crisp diagonal slash through Ø indicating inactive gate
                val r = w * 0.105f
                val ec = Offset(cx, h * 0.505f)
                drawCircle(
                    color = accent.copy(alpha = 0.7f),
                    radius = r,
                    center = ec,
                    style = Stroke(width = sw * 0.9f)
                )
                drawLine(
                    color = accent,
                    start = Offset(ec.x - r * 1.05f, ec.y - r * 1.05f),
                    end = Offset(ec.x + r * 1.05f, ec.y + r * 1.05f),
                    strokeWidth = sw,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

/**
 * Full-bleed Proton VPN v6-style top atmospheric status mist (pure vertical gradient wash,
 * zero RenderEffect shaders, zero background overhead).
 */
@Composable
fun TopAtmosphericGlow(
    shieldState: ShieldState,
    modifier: Modifier = Modifier,
    height: Dp = 270.dp
) {
    val colors = NullgateTheme.colors
    val glowColor = when (shieldState) {
        ShieldState.PROTECTED -> colors.emeraldGlow
        ShieldState.PAUSED, ShieldState.CONFLICT -> colors.amberGlow
        ShieldState.UNPROTECTED -> colors.crimsonGlow
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to glowColor,
                        0.55f to glowColor.copy(alpha = glowColor.alpha * 0.38f),
                        1.0f to Color.Transparent
                    )
                )
            )
    )
}
