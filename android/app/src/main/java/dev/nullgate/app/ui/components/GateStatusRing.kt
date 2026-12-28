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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.nullgate.app.state.GateStatus
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

/**
 * Centered 144.dp circular Shield Power Dial radiating a soft static radial wash behind it.
 * Exact 144.dp layout bounds so vertical spacing below the dial is mathematically crisp.
 * Zero RenderEffect blur shaders, zero infinite 60fps animations, zero bitmaps.
 */
@Composable
fun ShieldPowerDial(
    gateStatus: GateStatus,
    pauseClockLabel: String,
    pauseIndefinite: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    val accent = when (gateStatus) {
        GateStatus.ARMED -> colors.emerald
        GateStatus.PAUSED -> colors.amber
        GateStatus.OFF -> colors.coral
    }
    val glowColor = when (gateStatus) {
        GateStatus.ARMED -> colors.emeraldGlow
        GateStatus.PAUSED -> colors.amberGlow
        GateStatus.OFF -> colors.coralGlow
    }
    val innerDiscFill = if (colors.isDark) colors.surfaceSubtle else Color.White
    val accessibilityLabel = when (gateStatus) {
        GateStatus.ARMED -> "Turn off protection"
        GateStatus.PAUSED -> "Resume protection"
        GateStatus.OFF -> "Turn on protection"
    }

    Box(
        modifier = modifier
            .size(144.dp)
            .drawBehind {
                // Radiate gentle static halo beyond the 144.dp dial without adding layout padding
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
            .semantics { contentDescription = accessibilityLabel }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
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
                color = accent.copy(alpha = if (gateStatus == GateStatus.OFF) 0.22f else 0.30f),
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
            drawCircle(
                color = if (gateStatus == GateStatus.OFF) {
                    colors.divider
                } else {
                    accent.copy(alpha = 0.72f)
                },
                radius = innerR,
                center = Offset(cx, cy),
                style = Stroke(width = 1.5.dp.toPx())
            )

            // Inside emblem for Armed & Off (Paused renders live countdown text cleanly)
            if (gateStatus != GateStatus.PAUSED) {
                val emblemTint = if (gateStatus == GateStatus.ARMED) {
                    colors.emerald
                } else {
                    colors.textSecondary
                }
                val s = innerR * 0.92f
                val shieldTop = cy - s * 0.56f
                val shieldBottom = cy + s * 0.58f
                val shieldHalfW = s * 0.44f

                val shieldPath = Path().apply {
                    moveTo(cx, shieldTop)
                    lineTo(cx + shieldHalfW, shieldTop + s * 0.17f)
                    lineTo(cx + shieldHalfW * 0.94f, cy + s * 0.06f)
                    cubicTo(
                        cx + shieldHalfW * 0.86f, cy + s * 0.34f,
                        cx + shieldHalfW * 0.44f, cy + s * 0.48f,
                        cx, shieldBottom
                    )
                    cubicTo(
                        cx - shieldHalfW * 0.44f, cy + s * 0.48f,
                        cx - shieldHalfW * 0.86f, cy + s * 0.34f,
                        cx - shieldHalfW * 0.94f, cy + s * 0.06f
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

                // Ø aperture emblem centered inside shield
                val orbCenter = Offset(cx, cy + s * 0.02f)
                val orbR = s * 0.175f
                drawCircle(
                    color = emblemTint,
                    radius = orbR,
                    center = orbCenter,
                    style = Stroke(width = sw)
                )
                drawLine(
                    color = emblemTint,
                    start = Offset(orbCenter.x - orbR * 0.96f, orbCenter.y + orbR * 0.96f),
                    end = Offset(orbCenter.x + orbR * 0.96f, orbCenter.y - orbR * 0.96f),
                    strokeWidth = sw,
                    cap = StrokeCap.Round
                )
            }
        }

        if (gateStatus == GateStatus.PAUSED) {
            Text(
                text = if (pauseIndefinite) "Paused" else pauseClockLabel,
                style = if (pauseIndefinite) {
                    NullgateTextStyles.TopBarTitle
                } else {
                    NullgateTextStyles.DialTimer
                },
                color = colors.amber,
                maxLines = 1
            )
        }
    }
}
