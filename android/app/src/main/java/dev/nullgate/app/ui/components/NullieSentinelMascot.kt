package dev.nullgate.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.nullgate.app.state.GateStatus
import dev.nullgate.app.ui.theme.NullgateTheme

enum class NullieMood {
    ARMED,
    PAUSED,
    OFF,
    CONFLICT
}

fun resolveNullieMood(
    gateStatus: GateStatus,
    privateDnsConflict: Boolean,
    upstreamDegraded: Boolean
): NullieMood = when {
    privateDnsConflict || upstreamDegraded -> NullieMood.CONFLICT
    gateStatus == GateStatus.ARMED -> NullieMood.ARMED
    gateStatus == GateStatus.PAUSED -> NullieMood.PAUSED
    else -> NullieMood.OFF
}

/**
 * "Nullie" — Expressive geometric Shield-Owl Sentinel mascot rendered in pure Compose Canvas.
 * Zero bitmaps, zero Lottie, zero idle animations: instant sub-millisecond vector draw.
 */
@Composable
fun NullieSentinelMascot(
    mood: NullieMood,
    modifier: Modifier = Modifier,
    size: Dp = 92.dp
) {
    val colors = NullgateTheme.colors
    val bodyMain: Color
    val bodyGloss: Color
    val bodyShade: Color
    val haloColor: Color

    when (mood) {
        NullieMood.ARMED -> {
            bodyMain = colors.gateActive
            bodyGloss = colors.gateActiveGloss
            bodyShade = colors.gateActiveLip
            haloColor = colors.gateActive
        }
        NullieMood.PAUSED -> {
            bodyMain = colors.gateBlocked
            bodyGloss = colors.gateBlockedGloss
            bodyShade = colors.gateBlockedLip
            haloColor = colors.gateBlocked
        }
        NullieMood.OFF -> {
            bodyMain = Color(0xFF52656D)
            bodyGloss = Color(0xFF6B818A)
            bodyShade = Color(0xFF37464F)
            haloColor = Color(0xFF52656D)
        }
        NullieMood.CONFLICT -> {
            bodyMain = colors.beeGold
            bodyGloss = colors.beeGoldGloss
            bodyShade = colors.beeGoldLip
            haloColor = colors.beeGold
        }
    }

    val pupilColor = Color(0xFF131F24)
    val beakTop = Color(0xFFFFC800)
    val beakBottom = Color(0xFFE5A400)
    val alertRed = colors.gateDanger

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w * 0.50f
        val cy = h * 0.53f

        // 1. Soft flat concentric halo behind Nullie (zero blur shader)
        drawCircle(
            color = haloColor.copy(alpha = if (colors.isDark) 0.14f else 0.16f),
            radius = w * 0.48f,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = haloColor.copy(alpha = if (colors.isDark) 0.22f else 0.20f),
            radius = w * 0.39f,
            center = Offset(cx, cy)
        )

        // 2. Cute side shield-wing nubs
        drawRoundRect(
            color = bodyShade,
            topLeft = Offset(w * 0.10f, h * 0.44f),
            size = Size(w * 0.14f, h * 0.26f),
            cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
        )
        drawRoundRect(
            color = bodyShade,
            topLeft = Offset(w * 0.76f, h * 0.44f),
            size = Size(w * 0.14f, h * 0.26f),
            cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
        )

        // 3. Cute owl ear tufts
        val leftEar = Path().apply {
            moveTo(w * 0.22f, h * 0.34f)
            lineTo(w * 0.19f, h * 0.14f)
            lineTo(w * 0.38f, h * 0.23f)
            close()
        }
        val rightEar = Path().apply {
            moveTo(w * 0.78f, h * 0.34f)
            lineTo(w * 0.81f, h * 0.14f)
            lineTo(w * 0.62f, h * 0.23f)
            close()
        }
        drawPath(leftEar, color = bodyShade)
        drawPath(rightEar, color = bodyShade)

        // 4. Rounded armored shield-owl body silhouette (bottom shade lip + main face)
        val shieldLip = buildShieldBodyPath(w, h, yOffset = h * 0.035f)
        drawPath(shieldLip, color = bodyShade)

        val shieldBody = buildShieldBodyPath(w, h, yOffset = 0f)
        drawPath(shieldBody, color = bodyMain)

        // 5. Glossy head specular highlight crescent
        drawRoundRect(
            color = bodyGloss.copy(alpha = 0.65f),
            topLeft = Offset(w * 0.28f, h * 0.23f),
            size = Size(w * 0.44f, h * 0.075f),
            cornerRadius = CornerRadius(h * 0.04f, h * 0.04f)
        )

        // 6. Soft armored chest plate
        val chestPath = Path().apply {
            moveTo(w * 0.30f, h * 0.66f)
            quadraticTo(w * 0.50f, h * 0.62f, w * 0.70f, h * 0.66f)
            quadraticTo(w * 0.66f, h * 0.84f, w * 0.50f, h * 0.87f)
            quadraticTo(w * 0.34f, h * 0.84f, w * 0.30f, h * 0.66f)
            close()
        }
        drawPath(chestPath, color = bodyGloss.copy(alpha = 0.45f))

        // Mini Ø emblem on Nullie's chest
        val emblemCenter = Offset(cx, h * 0.755f)
        val emblemR = w * 0.056f
        val emblemStroke = w * 0.024f
        drawCircle(
            color = Color.White.copy(alpha = 0.92f),
            radius = emblemR,
            center = emblemCenter,
            style = Stroke(width = emblemStroke)
        )
        drawLine(
            color = Color.White.copy(alpha = 0.92f),
            start = Offset(emblemCenter.x - emblemR * 0.9f, emblemCenter.y + emblemR * 0.9f),
            end = Offset(emblemCenter.x + emblemR * 0.9f, emblemCenter.y - emblemR * 0.9f),
            strokeWidth = emblemStroke,
            cap = StrokeCap.Round
        )

        // 7. Expressive face & eyes (4 moods!)
        val leftEye = Offset(w * 0.365f, h * 0.455f)
        val rightEye = Offset(w * 0.635f, h * 0.455f)
        val eyeR = w * 0.125f

        when (mood) {
            NullieMood.OFF -> {
                // Soft light eye masks + peacefully closed resting arcs (◡ ◡)
                drawCircle(color = Color.White.copy(alpha = 0.85f), radius = eyeR, center = leftEye)
                drawCircle(color = Color.White.copy(alpha = 0.85f), radius = eyeR, center = rightEye)
                val arcStroke = Stroke(width = w * 0.032f, cap = StrokeCap.Round)
                val arcSize = Size(eyeR * 1.15f, eyeR * 0.85f)
                drawArc(
                    color = pupilColor,
                    startAngle = 15f,
                    sweepAngle = 150f,
                    useCenter = false,
                    topLeft = Offset(leftEye.x - arcSize.width / 2f, leftEye.y - arcSize.height * 0.35f),
                    size = arcSize,
                    style = arcStroke
                )
                drawArc(
                    color = pupilColor,
                    startAngle = 15f,
                    sweepAngle = 150f,
                    useCenter = false,
                    topLeft = Offset(rightEye.x - arcSize.width / 2f, rightEye.y - arcSize.height * 0.35f),
                    size = arcSize,
                    style = arcStroke
                )
            }

            NullieMood.PAUSED -> {
                // Big white eyes + lower pupils + cozy half-closed sleepy eyelids
                drawCircle(color = Color.White, radius = eyeR, center = leftEye)
                drawCircle(color = Color.White, radius = eyeR, center = rightEye)
                val pupilR = eyeR * 0.54f
                drawCircle(color = pupilColor, radius = pupilR, center = Offset(leftEye.x, leftEye.y + eyeR * 0.16f))
                drawCircle(color = pupilColor, radius = pupilR, center = Offset(rightEye.x, rightEye.y + eyeR * 0.16f))
                drawCircle(color = Color.White, radius = pupilR * 0.30f, center = Offset(leftEye.x - pupilR * 0.25f, leftEye.y + eyeR * 0.05f))
                drawCircle(color = Color.White, radius = pupilR * 0.30f, center = Offset(rightEye.x - pupilR * 0.25f, rightEye.y + eyeR * 0.05f))
                // Sleepy upper eyelids covering top ~45%
                drawArc(
                    color = bodyShade,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(leftEye.x - eyeR * 1.05f, leftEye.y - eyeR * 1.05f),
                    size = Size(eyeR * 2.1f, eyeR * 1.95f)
                )
                drawArc(
                    color = bodyShade,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(rightEye.x - eyeR * 1.05f, rightEye.y - eyeR * 1.05f),
                    size = Size(eyeR * 2.1f, eyeR * 1.95f)
                )
                // Crisp eyelid line
                drawLine(
                    color = pupilColor,
                    start = Offset(leftEye.x - eyeR, leftEye.y - eyeR * 0.06f),
                    end = Offset(leftEye.x + eyeR, leftEye.y - eyeR * 0.06f),
                    strokeWidth = w * 0.025f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = pupilColor,
                    start = Offset(rightEye.x - eyeR, rightEye.y - eyeR * 0.06f),
                    end = Offset(rightEye.x + eyeR, rightEye.y - eyeR * 0.06f),
                    strokeWidth = w * 0.025f,
                    cap = StrokeCap.Round
                )
            }

            NullieMood.ARMED, NullieMood.CONFLICT -> {
                drawCircle(color = Color.White, radius = eyeR, center = leftEye)
                drawCircle(color = Color.White, radius = eyeR, center = rightEye)
                val pupilR = if (mood == NullieMood.CONFLICT) eyeR * 0.48f else eyeR * 0.58f
                val lookDx = if (mood == NullieMood.ARMED) eyeR * 0.08f else 0f
                val lookDy = if (mood == NullieMood.ARMED) -eyeR * 0.06f else 0f
                drawCircle(color = pupilColor, radius = pupilR, center = Offset(leftEye.x + lookDx, leftEye.y + lookDy))
                drawCircle(color = pupilColor, radius = pupilR, center = Offset(rightEye.x + lookDx, rightEye.y + lookDy))
                // Bright sparkle catchlights
                drawCircle(
                    color = Color.White,
                    radius = pupilR * 0.34f,
                    center = Offset(leftEye.x + lookDx - pupilR * 0.28f, leftEye.y + lookDy - pupilR * 0.28f)
                )
                drawCircle(
                    color = Color.White,
                    radius = pupilR * 0.34f,
                    center = Offset(rightEye.x + lookDx - pupilR * 0.28f, rightEye.y + lookDy - pupilR * 0.28f)
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.85f),
                    radius = pupilR * 0.16f,
                    center = Offset(leftEye.x + lookDx + pupilR * 0.26f, leftEye.y + lookDy + pupilR * 0.26f)
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.85f),
                    radius = pupilR * 0.16f,
                    center = Offset(rightEye.x + lookDx + pupilR * 0.26f, rightEye.y + lookDy + pupilR * 0.26f)
                )

                if (mood == NullieMood.CONFLICT) {
                    // Expressive concerned brows
                    val browStroke = w * 0.032f
                    drawLine(
                        color = pupilColor,
                        start = Offset(leftEye.x - eyeR * 0.85f, leftEye.y - eyeR * 0.95f),
                        end = Offset(leftEye.x + eyeR * 0.65f, leftEye.y - eyeR * 1.25f),
                        strokeWidth = browStroke,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = pupilColor,
                        start = Offset(rightEye.x + eyeR * 0.85f, rightEye.y - eyeR * 0.95f),
                        end = Offset(rightEye.x - eyeR * 0.65f, rightEye.y - eyeR * 1.25f),
                        strokeWidth = browStroke,
                        cap = StrokeCap.Round
                    )
                }
            }
        }

        // 8. Cute Bee Gold diamond beak
        val beakTopPath = Path().apply {
            moveTo(cx, h * 0.50f)
            lineTo(cx + w * 0.075f, h * 0.56f)
            lineTo(cx, h * 0.59f)
            lineTo(cx - w * 0.075f, h * 0.56f)
            close()
        }
        val beakBottomPath = Path().apply {
            moveTo(cx - w * 0.068f, h * 0.56f)
            lineTo(cx + w * 0.068f, h * 0.56f)
            lineTo(cx, h * 0.635f)
            close()
        }
        drawPath(beakBottomPath, color = if (mood == NullieMood.CONFLICT) Color(0xFFCC7800) else beakBottom)
        drawPath(beakTopPath, color = if (mood == NullieMood.CONFLICT) Color(0xFFFF9600) else beakTop)

        // 9. Conflict alert `!` badge docked at top-right
        if (mood == NullieMood.CONFLICT) {
            val badgeCenter = Offset(w * 0.82f, h * 0.20f)
            val badgeR = w * 0.145f
            drawCircle(color = Color.White, radius = badgeR + w * 0.025f, center = badgeCenter)
            drawCircle(color = alertRed, radius = badgeR, center = badgeCenter)
            drawLine(
                color = Color.White,
                start = Offset(badgeCenter.x, badgeCenter.y - badgeR * 0.45f),
                end = Offset(badgeCenter.x, badgeCenter.y + badgeR * 0.10f),
                strokeWidth = w * 0.042f,
                cap = StrokeCap.Round
            )
            drawCircle(
                color = Color.White,
                radius = w * 0.024f,
                center = Offset(badgeCenter.x, badgeCenter.y + badgeR * 0.44f)
            )
        }
    }
}

private fun buildShieldBodyPath(w: Float, h: Float, yOffset: Float): Path {
    return Path().apply {
        moveTo(w * 0.20f, h * 0.32f + yOffset)
        // Smooth top dome
        cubicTo(
            w * 0.20f, h * 0.17f + yOffset,
            w * 0.80f, h * 0.17f + yOffset,
            w * 0.80f, h * 0.32f + yOffset
        )
        // Right armored flank tapering softly to rounded shield base
        cubicTo(
            w * 0.83f, h * 0.62f + yOffset,
            w * 0.74f, h * 0.86f + yOffset,
            w * 0.50f, h * 0.91f + yOffset
        )
        // Left armored flank back up
        cubicTo(
            w * 0.26f, h * 0.86f + yOffset,
            w * 0.17f, h * 0.62f + yOffset,
            w * 0.20f, h * 0.32f + yOffset
        )
        close()
    }
}
