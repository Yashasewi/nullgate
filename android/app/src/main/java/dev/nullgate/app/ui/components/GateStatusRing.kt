package dev.nullgate.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.nullgate.app.state.GateStatus
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

/**
 * Centered 144.dp circular Shield Power Dial with a tactile concentric power-ring arc + top stem
 * cue (instantly recognizable on/off toggle) and soft static radial atmospheric wash behind it.
 * Zero RenderEffect blur shaders, zero infinite 60fps animations, zero bitmaps.
 */
@Composable
fun ShieldPowerDial(
    gateStatus: GateStatus,
    pauseClockLabel: String,
    pauseIndefinite: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    isSettingUp: Boolean = false
) {
    val colors = NullgateTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    val accent = when {
        gateStatus == GateStatus.ARMED && isSettingUp -> colors.amber
        gateStatus == GateStatus.ARMED -> colors.emerald
        gateStatus == GateStatus.PAUSED -> colors.amber
        else -> colors.coral
    }
    val glowColor = when {
        gateStatus == GateStatus.ARMED && isSettingUp -> colors.amberGlow
        gateStatus == GateStatus.ARMED -> colors.emeraldGlow
        gateStatus == GateStatus.PAUSED -> colors.amberGlow
        else -> colors.coralGlow
    }
    val innerDiscFill = if (colors.isDark) colors.surfaceSubtle else Color.White
    val accessibilityLabel = when (gateStatus) {
        GateStatus.ARMED -> "Turn off protection"
        GateStatus.PAUSED -> "Resume protection"
        GateStatus.OFF -> "Turn on protection"
    }
    val statusStateDescription = when {
        gateStatus == GateStatus.ARMED && isSettingUp -> "Setting up"
        gateStatus == GateStatus.ARMED -> "Protected"
        gateStatus == GateStatus.PAUSED -> "Paused"
        else -> "Off"
    }

    Box(
        modifier = modifier
            .size(144.dp)
            .drawBehind {
                val center = Offset(size.width / 2f, size.height / 2f)
                val glowRadius = size.minDimension * 1.28f
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to glowColor,
                            0.42f to glowColor.copy(alpha = glowColor.alpha * 0.62f),
                            0.72f to glowColor.copy(alpha = glowColor.alpha * 0.16f),
                            1.0f to Color.Transparent
                        ),
                        center = center,
                        radius = glowRadius
                    ),
                    radius = glowRadius,
                    center = center
                )
            }
            .alpha(if (pressed) 0.86f else 1f)
            .clip(CircleShape)
            .semantics {
                role = Role.Switch
                stateDescription = statusStateDescription
                contentDescription = accessibilityLabel
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Switch,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onTap()
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val outerR = size.minDimension / 2f - 1.dp.toPx()
            val innerR = outerR - 13.dp.toPx()

            // Outer whisper-thin concentric halo ring
            drawCircle(
                color = accent.copy(alpha = if (colors.isDark) 0.055f else 0.065f),
                radius = outerR,
                center = Offset(cx, cy)
            )
            drawCircle(
                color = accent.copy(alpha = if (gateStatus == GateStatus.OFF) 0.25f else 0.30f),
                radius = outerR,
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx())
            )

            // Inner tactile circular dial disc
            drawCircle(
                color = innerDiscFill,
                radius = innerR,
                center = Offset(cx, cy)
            )

            if (gateStatus == GateStatus.PAUSED) {
                // Closed amber ring for Paused state
                drawCircle(
                    color = accent.copy(alpha = 0.78f),
                    radius = innerR,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.75.dp.toPx())
                )

                // Indefinite pause draws a clean architectural pause glyph (||) instead of repeating "Paused"
                if (pauseIndefinite) {
                    val barW = 5.dp.toPx()
                    val barH = 26.dp.toPx()
                    val gap = 9.dp.toPx()
                    val corner = CornerRadius(barW / 2f, barW / 2f)
                    val topY = cy - barH / 2f
                    drawRoundRect(
                        color = accent,
                        topLeft = Offset(cx - gap / 2f - barW, topY),
                        size = Size(barW, barH),
                        cornerRadius = corner
                    )
                    drawRoundRect(
                        color = accent,
                        topLeft = Offset(cx + gap / 2f, topY),
                        size = Size(barW, barH),
                        cornerRadius = corner
                    )
                }
            } else {
                // Sleek Dieter Rams power-ring arc with 12 o'clock power stem cue
                val ringTint = if (gateStatus == GateStatus.ARMED) {
                    accent.copy(alpha = 0.80f)
                } else {
                    colors.controlOutline
                }
                val ringStroke = 1.9.dp.toPx()
                val arcTopLeft = Offset(cx - innerR, cy - innerR)
                val arcSize = Size(innerR * 2f, innerR * 2f)

                drawArc(
                    color = ringTint,
                    startAngle = -68f,
                    sweepAngle = 316f,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = ringStroke, cap = StrokeCap.Round)
                )

                // Crisp 12 o'clock vertical power stem bridging the top gap
                val stemHalf = 5.5.dp.toPx()
                val stemCenterY = cy - innerR
                drawLine(
                    color = ringTint,
                    start = Offset(cx, stemCenterY - stemHalf),
                    end = Offset(cx, stemCenterY + stemHalf),
                    strokeWidth = ringStroke,
                    cap = StrokeCap.Round
                )

                // Geometric Ø shield emblem centered inside the power dial
                val emblemTint = if (gateStatus == GateStatus.ARMED) {
                    accent
                } else {
                    colors.textSecondary
                }
                val s = innerR * 0.88f
                val shieldTop = cy - s * 0.54f
                val shieldBottom = cy + s * 0.58f
                val shieldHalfW = s * 0.43f

                val shieldPath = Path().apply {
                    moveTo(cx, shieldTop)
                    lineTo(cx + shieldHalfW, shieldTop + s * 0.17f)
                    lineTo(cx + shieldHalfW * 0.94f, cy + s * 0.07f)
                    cubicTo(
                        cx + shieldHalfW * 0.86f, cy + s * 0.34f,
                        cx + shieldHalfW * 0.44f, cy + s * 0.48f,
                        cx, shieldBottom
                    )
                    cubicTo(
                        cx - shieldHalfW * 0.44f, cy + s * 0.48f,
                        cx - shieldHalfW * 0.86f, cy + s * 0.34f,
                        cx - shieldHalfW * 0.94f, cy + s * 0.07f
                    )
                    lineTo(cx - shieldHalfW, shieldTop + s * 0.17f)
                    close()
                }
                val sw = 2.dp.toPx()
                drawPath(
                    path = shieldPath,
                    color = emblemTint,
                    style = Stroke(width = sw, join = StrokeJoin.Round)
                )

                val orbCenter = Offset(cx, cy + s * 0.03f)
                val orbR = s * 0.17f
                drawCircle(
                    color = emblemTint,
                    radius = orbR,
                    center = orbCenter,
                    style = Stroke(width = sw)
                )
                drawLine(
                    color = emblemTint,
                    start = Offset(orbCenter.x - orbR * 0.95f, orbCenter.y + orbR * 0.95f),
                    end = Offset(orbCenter.x + orbR * 0.95f, orbCenter.y - orbR * 0.95f),
                    strokeWidth = sw,
                    cap = StrokeCap.Round
                )
            }
        }

        if (gateStatus == GateStatus.PAUSED && !pauseIndefinite) {
            Text(
                text = pauseClockLabel,
                style = NullgateTextStyles.DialTimer,
                color = colors.amber,
                maxLines = 1
            )
        }
    }
}
