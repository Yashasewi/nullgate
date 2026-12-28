package dev.nullgate.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

/**
 * Signature Nullgate Ø aperture emblem (Feather Green + Fox Orange).
 */
@Composable
fun NullgateMark(
    gateStatus: GateStatus,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp
) {
    val colors = NullgateTheme.colors
    val primaryArc = when (gateStatus) {
        GateStatus.ARMED -> colors.gateActive
        GateStatus.PAUSED -> colors.gateBlocked
        GateStatus.OFF -> colors.textMuted
    }
    val secondaryArc = when (gateStatus) {
        GateStatus.ARMED -> colors.gateBlocked
        GateStatus.PAUSED -> colors.beeGold
        GateStatus.OFF -> colors.hairline
    }

    Canvas(modifier = modifier.size(size)) {
        val stroke = Stroke(width = this.size.minDimension * 0.11f, cap = StrokeCap.Round)
        val inset = stroke.width * 0.85f
        val arcSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)
        val topLeft = Offset(inset, inset)

        drawArc(
            color = primaryArc,
            startAngle = 35f,
            sweepAngle = 235f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = stroke
        )
        drawArc(
            color = secondaryArc,
            startAngle = -68f,
            sweepAngle = 82f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = stroke
        )

        val w = this.size.width
        val h = this.size.height
        val barStroke = this.size.minDimension * 0.095f
        val barColor = colors.textPrimary
        drawCircle(
            color = barColor,
            radius = this.size.minDimension * 0.17f,
            center = Offset(w * 0.50f, h * 0.50f),
            style = Stroke(width = barStroke)
        )
        drawLine(
            color = barColor,
            start = Offset(w * 0.34f, h * 0.66f),
            end = Offset(w * 0.66f, h * 0.34f),
            strokeWidth = barStroke,
            cap = StrokeCap.Round
        )
    }
}

/**
 * Tactile Duolingo rounded icon badge with `3.dp` darker bottom lip for metric cards.
 */
@Composable
fun DuoIconBadge(
    faceColor: Color,
    lipColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(11.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(lipColor)
            .padding(bottom = 3.dp)
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(faceColor),
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}

// =============================================================================
// Joyful Duolingo-style Colorful Nav Icons
// =============================================================================

@Composable
fun GateNavIcon(active: Boolean, modifier: Modifier = Modifier) {
    val colors = NullgateTheme.colors
    val main = if (active) colors.gateActive else colors.textMuted
    val inner = if (active) Color.White else colors.bgCanvas
    Canvas(modifier = modifier.size(22.dp)) {
        val path = Path().apply {
            moveTo(size.width * 0.50f, size.height * 0.08f)
            lineTo(size.width * 0.86f, size.height * 0.24f)
            lineTo(size.width * 0.84f, size.height * 0.56f)
            quadraticTo(size.width * 0.80f, size.height * 0.84f, size.width * 0.50f, size.height * 0.94f)
            quadraticTo(size.width * 0.20f, size.height * 0.84f, size.width * 0.16f, size.height * 0.56f)
            lineTo(size.width * 0.14f, size.height * 0.24f)
            close()
        }
        drawPath(path, color = main)
        drawCircle(
            color = inner,
            radius = size.minDimension * 0.16f,
            center = Offset(size.width * 0.50f, size.height * 0.50f),
            style = Stroke(width = 2.dp.toPx())
        )
        drawLine(
            color = inner,
            start = Offset(size.width * 0.36f, size.height * 0.64f),
            end = Offset(size.width * 0.64f, size.height * 0.36f),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun ActivityNavIcon(active: Boolean, modifier: Modifier = Modifier) {
    val colors = NullgateTheme.colors
    val tint = if (active) colors.gateBlocked else colors.textMuted
    Canvas(modifier = modifier.size(22.dp)) {
        val sw = 2.5.dp.toPx()
        val path = Path().apply {
            moveTo(size.width * 0.08f, size.height * 0.55f)
            lineTo(size.width * 0.28f, size.height * 0.55f)
            lineTo(size.width * 0.42f, size.height * 0.18f)
            lineTo(size.width * 0.58f, size.height * 0.82f)
            lineTo(size.width * 0.72f, size.height * 0.45f)
            lineTo(size.width * 0.92f, size.height * 0.45f)
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
fun RulesNavIcon(active: Boolean, modifier: Modifier = Modifier) {
    val colors = NullgateTheme.colors
    val tint = if (active) colors.gateCached else colors.textMuted
    Canvas(modifier = modifier.size(22.dp)) {
        val sw = 2.4.dp.toPx()
        val ys = listOf(0.24f, 0.50f, 0.76f)
        ys.forEachIndexed { idx, frac ->
            val y = size.height * frac
            val xEnd = if (idx == 1) 0.76f else 0.88f
            drawCircle(color = tint, radius = 2.4.dp.toPx(), center = Offset(size.width * 0.16f, y))
            drawLine(
                color = tint,
                start = Offset(size.width * 0.36f, y),
                end = Offset(size.width * xEnd, y),
                strokeWidth = sw,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun InsightsNavIcon(active: Boolean, modifier: Modifier = Modifier) {
    val colors = NullgateTheme.colors
    val c1 = if (active) colors.gateCached else colors.textMuted
    val c2 = if (active) colors.beetlePurple else colors.textMuted
    val c3 = if (active) colors.gateActive else colors.textMuted
    Canvas(modifier = modifier.size(22.dp)) {
        val barW = 4.5.dp.toPx()
        val corner = CornerRadius(2.5.dp.toPx())
        val bottom = size.height * 0.88f
        drawRoundRect(
            color = c1,
            topLeft = Offset(size.width * 0.14f, size.height * 0.46f),
            size = Size(barW, bottom - size.height * 0.46f),
            cornerRadius = corner
        )
        drawRoundRect(
            color = c2,
            topLeft = Offset(size.width * 0.41f, size.height * 0.16f),
            size = Size(barW, bottom - size.height * 0.16f),
            cornerRadius = corner
        )
        drawRoundRect(
            color = c3,
            topLeft = Offset(size.width * 0.68f, size.height * 0.34f),
            size = Size(barW, bottom - size.height * 0.34f),
            cornerRadius = corner
        )
    }
}

@Composable
fun SettingsNavIcon(active: Boolean, modifier: Modifier = Modifier) {
    val colors = NullgateTheme.colors
    val tint = if (active) colors.beeGold else colors.textMuted
    Canvas(modifier = modifier.size(22.dp)) {
        val sw = 2.1.dp.toPx()
        val rows = listOf(0.24f to 0.36f, 0.50f to 0.68f, 0.76f to 0.42f)
        rows.forEach { (yFrac, knobX) ->
            val y = size.height * yFrac
            drawLine(
                color = tint,
                start = Offset(size.width * 0.10f, y),
                end = Offset(size.width * 0.90f, y),
                strokeWidth = sw,
                cap = StrokeCap.Round
            )
            drawCircle(
                color = tint,
                radius = 3.2.dp.toPx(),
                center = Offset(size.width * knobX, y)
            )
        }
    }
}

// =============================================================================
// Expressive Duolingo Metric & Stat Glyphs
// =============================================================================

@Composable
fun FlameGlyphIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 15.dp) {
    Canvas(modifier = modifier.size(size)) {
        val path = Path().apply {
            moveTo(this@Canvas.size.width * 0.52f, this@Canvas.size.height * 0.08f)
            cubicTo(
                this@Canvas.size.width * 0.88f, this@Canvas.size.height * 0.35f,
                this@Canvas.size.width * 0.90f, this@Canvas.size.height * 0.88f,
                this@Canvas.size.width * 0.50f, this@Canvas.size.height * 0.94f
            )
            cubicTo(
                this@Canvas.size.width * 0.10f, this@Canvas.size.height * 0.88f,
                this@Canvas.size.width * 0.14f, this@Canvas.size.height * 0.42f,
                this@Canvas.size.width * 0.36f, this@Canvas.size.height * 0.30f
            )
            quadraticTo(
                this@Canvas.size.width * 0.34f, this@Canvas.size.height * 0.46f,
                this@Canvas.size.width * 0.46f, this@Canvas.size.height * 0.42f
            )
            quadraticTo(
                this@Canvas.size.width * 0.42f, this@Canvas.size.height * 0.22f,
                this@Canvas.size.width * 0.52f, this@Canvas.size.height * 0.08f
            )
            close()
        }
        drawPath(path, color = tint)
    }
}

@Composable
fun BoltGlyphIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 16.dp) {
    Canvas(modifier = modifier.size(size)) {
        val path = Path().apply {
            moveTo(this@Canvas.size.width * 0.58f, this@Canvas.size.height * 0.08f)
            lineTo(this@Canvas.size.width * 0.18f, this@Canvas.size.height * 0.56f)
            lineTo(this@Canvas.size.width * 0.48f, this@Canvas.size.height * 0.56f)
            lineTo(this@Canvas.size.width * 0.40f, this@Canvas.size.height * 0.94f)
            lineTo(this@Canvas.size.width * 0.82f, this@Canvas.size.height * 0.44f)
            lineTo(this@Canvas.size.width * 0.52f, this@Canvas.size.height * 0.44f)
            close()
        }
        drawPath(path, color = tint)
    }
}

@Composable
fun ShieldGlyphIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier = modifier.size(size)) {
        val path = Path().apply {
            moveTo(this@Canvas.size.width * 0.50f, this@Canvas.size.height * 0.10f)
            lineTo(this@Canvas.size.width * 0.86f, this@Canvas.size.height * 0.24f)
            lineTo(this@Canvas.size.width * 0.84f, this@Canvas.size.height * 0.56f)
            quadraticTo(this@Canvas.size.width * 0.78f, this@Canvas.size.height * 0.82f, this@Canvas.size.width * 0.50f, this@Canvas.size.height * 0.92f)
            quadraticTo(this@Canvas.size.width * 0.22f, this@Canvas.size.height * 0.82f, this@Canvas.size.width * 0.16f, this@Canvas.size.height * 0.56f)
            lineTo(this@Canvas.size.width * 0.14f, this@Canvas.size.height * 0.24f)
            close()
        }
        drawPath(path, color = tint)
    }
}

@Composable
fun SignalGlyphIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = 2.2.dp.toPx()
        val c = Offset(this@Canvas.size.width * 0.50f, this@Canvas.size.height * 0.78f)
        drawCircle(color = tint, radius = 2.2.dp.toPx(), center = c)
        drawArc(
            color = tint,
            startAngle = -140f,
            sweepAngle = 100f,
            useCenter = false,
            topLeft = Offset(this@Canvas.size.width * 0.25f, this@Canvas.size.height * 0.44f),
            size = Size(this@Canvas.size.width * 0.50f, this@Canvas.size.height * 0.56f),
            style = Stroke(width = sw, cap = StrokeCap.Round)
        )
        drawArc(
            color = tint,
            startAngle = -142f,
            sweepAngle = 104f,
            useCenter = false,
            topLeft = Offset(this@Canvas.size.width * 0.10f, this@Canvas.size.height * 0.20f),
            size = Size(this@Canvas.size.width * 0.80f, this@Canvas.size.height * 0.86f),
            style = Stroke(width = sw, cap = StrokeCap.Round)
        )
    }
}

@Composable
fun ChipGlyphIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = 1.9.dp.toPx()
        drawRoundRect(
            color = tint,
            topLeft = Offset(this@Canvas.size.width * 0.24f, this@Canvas.size.height * 0.24f),
            size = Size(this@Canvas.size.width * 0.52f, this@Canvas.size.height * 0.52f),
            cornerRadius = CornerRadius(3.dp.toPx())
        )
        listOf(0.36f, 0.64f).forEach { p ->
            drawLine(tint, Offset(this@Canvas.size.width * p, this@Canvas.size.height * 0.08f), Offset(this@Canvas.size.width * p, this@Canvas.size.height * 0.22f), sw, StrokeCap.Round)
            drawLine(tint, Offset(this@Canvas.size.width * p, this@Canvas.size.height * 0.78f), Offset(this@Canvas.size.width * p, this@Canvas.size.height * 0.92f), sw, StrokeCap.Round)
            drawLine(tint, Offset(this@Canvas.size.width * 0.08f, this@Canvas.size.height * p), Offset(this@Canvas.size.width * 0.22f, this@Canvas.size.height * p), sw, StrokeCap.Round)
            drawLine(tint, Offset(this@Canvas.size.width * 0.78f, this@Canvas.size.height * p), Offset(this@Canvas.size.width * 0.92f, this@Canvas.size.height * p), sw, StrokeCap.Round)
        }
    }
}

@Composable
fun TrophyGlyphIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this@Canvas.size.width
        val h = this@Canvas.size.height
        val cup = Path().apply {
            moveTo(w * 0.24f, h * 0.14f)
            lineTo(w * 0.76f, h * 0.14f)
            lineTo(w * 0.72f, h * 0.48f)
            quadraticTo(w * 0.50f, h * 0.66f, w * 0.28f, h * 0.48f)
            close()
        }
        drawPath(cup, color = tint)
        drawLine(tint, Offset(w * 0.50f, h * 0.56f), Offset(w * 0.50f, h * 0.78f), 2.6.dp.toPx(), StrokeCap.Round)
        drawLine(tint, Offset(w * 0.30f, h * 0.84f), Offset(w * 0.70f, h * 0.84f), 3.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
fun PrivacyEyeIcon(
    blurred: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(18.dp)) {
        val sw = 1.9.dp.toPx()
        val path = Path().apply {
            moveTo(size.width * 0.08f, size.height * 0.5f)
            quadraticTo(size.width * 0.5f, size.height * 0.14f, size.width * 0.92f, size.height * 0.5f)
            quadraticTo(size.width * 0.5f, size.height * 0.86f, size.width * 0.08f, size.height * 0.5f)
        }
        drawPath(path, color = tint, style = Stroke(width = sw, join = StrokeJoin.Round))
        drawCircle(
            color = tint,
            radius = size.minDimension * 0.13f,
            center = Offset(size.width * 0.5f, size.height * 0.5f),
            style = Stroke(width = sw)
        )
        if (blurred) {
            drawLine(
                color = tint,
                start = Offset(size.width * 0.18f, size.height * 0.82f),
                end = Offset(size.width * 0.82f, size.height * 0.18f),
                strokeWidth = sw,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun SearchGlyphIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(17.dp)) {
        val sw = 2.dp.toPx()
        val r = size.minDimension * 0.30f
        val c = Offset(size.width * 0.43f, size.height * 0.43f)
        drawCircle(color = tint, radius = r, center = c, style = Stroke(width = sw))
        drawLine(
            color = tint,
            start = Offset(c.x + r * 0.72f, c.y + r * 0.72f),
            end = Offset(size.width * 0.86f, size.height * 0.86f),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun SyncGlyphIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(16.dp)) {
        val sw = 2.dp.toPx()
        val inset = sw
        val s = Size(size.width - inset * 2, size.height - inset * 2)
        drawArc(
            color = tint,
            startAngle = -30f,
            sweepAngle = 250f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = s,
            style = Stroke(width = sw, cap = StrokeCap.Round)
        )
        drawLine(
            color = tint,
            start = Offset(size.width * 0.80f, size.height * 0.12f),
            end = Offset(size.width * 0.84f, size.height * 0.34f),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(size.width * 0.62f, size.height * 0.32f),
            end = Offset(size.width * 0.84f, size.height * 0.34f),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun WarningGlyphIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(20.dp)) {
        val sw = 2.dp.toPx()
        val path = Path().apply {
            moveTo(size.width * 0.50f, size.height * 0.12f)
            lineTo(size.width * 0.90f, size.height * 0.84f)
            lineTo(size.width * 0.10f, size.height * 0.84f)
            close()
        }
        drawPath(path, color = tint, style = Stroke(width = sw, join = StrokeJoin.Round))
        drawLine(
            color = tint,
            start = Offset(size.width * 0.50f, size.height * 0.38f),
            end = Offset(size.width * 0.50f, size.height * 0.60f),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
        drawCircle(
            color = tint,
            radius = 1.3.dp.toPx(),
            center = Offset(size.width * 0.50f, size.height * 0.73f)
        )
    }
}

@Composable
fun CopyGlyphIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(15.dp)) {
        val sw = 1.8.dp.toPx()
        drawRoundRect(
            color = tint,
            topLeft = Offset(size.width * 0.30f, size.height * 0.28f),
            size = Size(size.width * 0.56f, size.height * 0.60f),
            cornerRadius = CornerRadius(2.5.dp.toPx()),
            style = Stroke(width = sw)
        )
        drawLine(
            color = tint,
            start = Offset(size.width * 0.16f, size.height * 0.68f),
            end = Offset(size.width * 0.16f, size.height * 0.14f),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(size.width * 0.16f, size.height * 0.14f),
            end = Offset(size.width * 0.66f, size.height * 0.14f),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
    }
}
