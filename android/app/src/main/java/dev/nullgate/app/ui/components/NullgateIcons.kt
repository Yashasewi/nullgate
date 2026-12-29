package dev.nullgate.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.nullgate.app.ui.theme.NullgateTheme

/**
 * Minimal Ø brand mark for the whisper-quiet top bar.
 */
@Composable
fun NullgateMark(
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    tint: Color = NullgateTheme.colors.textPrimary
) {
    Canvas(modifier = modifier.size(size)) {
        val sw = this.size.minDimension * 0.105f
        val r = this.size.minDimension * 0.34f
        val c = Offset(this.size.width * 0.5f, this.size.height * 0.5f)
        drawCircle(
            color = tint,
            radius = r,
            center = c,
            style = Stroke(width = sw)
        )
        drawLine(
            color = tint,
            start = Offset(this.size.width * 0.20f, this.size.height * 0.80f),
            end = Offset(this.size.width * 0.80f, this.size.height * 0.20f),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
    }
}

// =============================================================================
// 4 Calm Minimal Stroke Navigation Icons
// =============================================================================

@Composable
fun HomeNavIcon(active: Boolean, modifier: Modifier = Modifier) {
    val colors = NullgateTheme.colors
    val tint = if (active) colors.textPrimary else colors.textMuted
    Canvas(modifier = modifier.size(21.dp)) {
        val sw = if (active) 1.95.dp.toPx() else 1.55.dp.toPx()
        val path = Path().apply {
            moveTo(size.width * 0.50f, size.height * 0.10f)
            lineTo(size.width * 0.84f, size.height * 0.25f)
            lineTo(size.width * 0.82f, size.height * 0.54f)
            quadraticTo(
                size.width * 0.77f,
                size.height * 0.80f,
                size.width * 0.50f,
                size.height * 0.90f
            )
            quadraticTo(
                size.width * 0.23f,
                size.height * 0.80f,
                size.width * 0.18f,
                size.height * 0.54f
            )
            lineTo(size.width * 0.16f, size.height * 0.25f)
            close()
        }
        drawPath(path, color = tint, style = Stroke(width = sw, join = StrokeJoin.Round))
        if (active) {
            drawCircle(
                color = tint,
                radius = size.minDimension * 0.10f,
                center = Offset(size.width * 0.50f, size.height * 0.50f)
            )
        }
    }
}

@Composable
fun ActivityNavIcon(active: Boolean, modifier: Modifier = Modifier) {
    val colors = NullgateTheme.colors
    val tint = if (active) colors.textPrimary else colors.textMuted
    Canvas(modifier = modifier.size(21.dp)) {
        val sw = if (active) 1.95.dp.toPx() else 1.55.dp.toPx()
        val path = Path().apply {
            moveTo(size.width * 0.10f, size.height * 0.54f)
            lineTo(size.width * 0.29f, size.height * 0.54f)
            lineTo(size.width * 0.42f, size.height * 0.22f)
            lineTo(size.width * 0.58f, size.height * 0.78f)
            lineTo(size.width * 0.71f, size.height * 0.46f)
            lineTo(size.width * 0.90f, size.height * 0.46f)
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
fun ListsNavIcon(active: Boolean, modifier: Modifier = Modifier) {
    val colors = NullgateTheme.colors
    val tint = if (active) colors.textPrimary else colors.textMuted
    Canvas(modifier = modifier.size(21.dp)) {
        val sw = if (active) 1.95.dp.toPx() else 1.55.dp.toPx()
        val ys = listOf(0.27f, 0.50f, 0.73f)
        ys.forEachIndexed { idx, frac ->
            val y = size.height * frac
            val endX = if (idx == 1) 0.74f else 0.86f
            drawCircle(
                color = tint,
                radius = if (active) 1.7.dp.toPx() else 1.4.dp.toPx(),
                center = Offset(size.width * 0.17f, y)
            )
            drawLine(
                color = tint,
                start = Offset(size.width * 0.34f, y),
                end = Offset(size.width * endX, y),
                strokeWidth = sw,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun SettingsNavIcon(active: Boolean, modifier: Modifier = Modifier) {
    val colors = NullgateTheme.colors
    val tint = if (active) colors.textPrimary else colors.textMuted
    Canvas(modifier = modifier.size(21.dp)) {
        val sw = if (active) 1.85.dp.toPx() else 1.5.dp.toPx()
        val rows = listOf(0.28f to 0.36f, 0.52f to 0.66f, 0.76f to 0.44f)
        rows.forEach { (yFrac, knobX) ->
            val y = size.height * yFrac
            drawLine(
                color = tint,
                start = Offset(size.width * 0.12f, y),
                end = Offset(size.width * 0.88f, y),
                strokeWidth = sw,
                cap = StrokeCap.Round
            )
            drawCircle(
                color = tint,
                radius = if (active) 2.7.dp.toPx() else 2.2.dp.toPx(),
                center = Offset(size.width * knobX, y)
            )
        }
    }
}

// =============================================================================
// Quiet Utility Glyphs
// =============================================================================

@Composable
fun PrivacyEyeIcon(
    blurred: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val sw = 1.6.dp.toPx()
        val path = Path().apply {
            moveTo(this@Canvas.size.width * 0.08f, this@Canvas.size.height * 0.5f)
            quadraticTo(
                this@Canvas.size.width * 0.5f,
                this@Canvas.size.height * 0.16f,
                this@Canvas.size.width * 0.92f,
                this@Canvas.size.height * 0.5f
            )
            quadraticTo(
                this@Canvas.size.width * 0.5f,
                this@Canvas.size.height * 0.84f,
                this@Canvas.size.width * 0.08f,
                this@Canvas.size.height * 0.5f
            )
        }
        drawPath(path, color = tint, style = Stroke(width = sw, join = StrokeJoin.Round))
        drawCircle(
            color = tint,
            radius = this.size.minDimension * 0.12f,
            center = Offset(this.size.width * 0.5f, this.size.height * 0.5f),
            style = Stroke(width = sw)
        )
        if (blurred) {
            drawLine(
                color = tint,
                start = Offset(this.size.width * 0.18f, this.size.height * 0.82f),
                end = Offset(this.size.width * 0.82f, this.size.height * 0.18f),
                strokeWidth = sw,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun SearchGlyphIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(16.dp)) {
        val sw = 1.6.dp.toPx()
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
fun WarningGlyphIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(17.dp)) {
        val sw = 1.65.dp.toPx()
        val path = Path().apply {
            moveTo(size.width * 0.50f, size.height * 0.13f)
            lineTo(size.width * 0.89f, size.height * 0.84f)
            lineTo(size.width * 0.11f, size.height * 0.84f)
            close()
        }
        drawPath(path, color = tint, style = Stroke(width = sw, join = StrokeJoin.Round))
        drawLine(
            color = tint,
            start = Offset(size.width * 0.50f, size.height * 0.39f),
            end = Offset(size.width * 0.50f, size.height * 0.60f),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
        drawCircle(
            color = tint,
            radius = 1.15.dp.toPx(),
            center = Offset(size.width * 0.50f, size.height * 0.73f)
        )
    }
}

@Composable
fun BackChevronIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(20.dp)) {
        val sw = 1.8.dp.toPx()
        val path = Path().apply {
            moveTo(size.width * 0.62f, size.height * 0.22f)
            lineTo(size.width * 0.32f, size.height * 0.50f)
            lineTo(size.width * 0.62f, size.height * 0.78f)
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
fun ForwardChevronIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(16.dp)) {
        val sw = 1.6.dp.toPx()
        val path = Path().apply {
            moveTo(size.width * 0.38f, size.height * 0.22f)
            lineTo(size.width * 0.68f, size.height * 0.50f)
            lineTo(size.width * 0.38f, size.height * 0.78f)
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
fun DisclosureChevronIcon(
    expanded: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(18.dp)) {
        val sw = 1.65.dp.toPx()
        val path = Path().apply {
            if (expanded) {
                moveTo(size.width * 0.24f, size.height * 0.62f)
                lineTo(size.width * 0.50f, size.height * 0.36f)
                lineTo(size.width * 0.76f, size.height * 0.62f)
            } else {
                moveTo(size.width * 0.24f, size.height * 0.38f)
                lineTo(size.width * 0.50f, size.height * 0.64f)
                lineTo(size.width * 0.76f, size.height * 0.38f)
            }
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
fun SyncRefreshIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 15.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val sw = 1.6.dp.toPx()
        val inset = sw * 1.15f
        val arcSize = androidx.compose.ui.geometry.Size(
            this.size.width - inset * 2f,
            this.size.height - inset * 2f
        )
        val topLeft = Offset(inset, inset)
        // Top-right curved arrow arc
        drawArc(
            color = tint,
            startAngle = -145f,
            sweepAngle = 120f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = sw, cap = StrokeCap.Round)
        )
        // Bottom-left curved arrow arc
        drawArc(
            color = tint,
            startAngle = 35f,
            sweepAngle = 120f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = sw, cap = StrokeCap.Round)
        )
        // Top-right arrowhead
        val topTip = Offset(this.size.width * 0.85f, this.size.height * 0.31f)
        drawLine(
            color = tint,
            start = Offset(topTip.x - this.size.width * 0.17f, topTip.y - this.size.height * 0.04f),
            end = topTip,
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(topTip.x - this.size.width * 0.02f, topTip.y - this.size.height * 0.19f),
            end = topTip,
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
        // Bottom-left arrowhead
        val botTip = Offset(this.size.width * 0.15f, this.size.height * 0.69f)
        drawLine(
            color = tint,
            start = Offset(botTip.x + this.size.width * 0.17f, botTip.y + this.size.height * 0.04f),
            end = botTip,
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(botTip.x + this.size.width * 0.02f, botTip.y + this.size.height * 0.19f),
            end = botTip,
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun TrashGlyphIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val sw = 1.6.dp.toPx()
        // Top lid bar
        drawLine(
            color = tint,
            start = Offset(this.size.width * 0.16f, this.size.height * 0.26f),
            end = Offset(this.size.width * 0.84f, this.size.height * 0.26f),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
        // Lid handle
        val handle = Path().apply {
            moveTo(this@Canvas.size.width * 0.37f, this@Canvas.size.height * 0.26f)
            lineTo(this@Canvas.size.width * 0.40f, this@Canvas.size.height * 0.14f)
            lineTo(this@Canvas.size.width * 0.60f, this@Canvas.size.height * 0.14f)
            lineTo(this@Canvas.size.width * 0.63f, this@Canvas.size.height * 0.26f)
        }
        drawPath(
            path = handle,
            color = tint,
            style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        // Tapered bin body
        val body = Path().apply {
            moveTo(this@Canvas.size.width * 0.24f, this@Canvas.size.height * 0.28f)
            lineTo(this@Canvas.size.width * 0.29f, this@Canvas.size.height * 0.84f)
            quadraticTo(
                this@Canvas.size.width * 0.30f,
                this@Canvas.size.height * 0.88f,
                this@Canvas.size.width * 0.35f,
                this@Canvas.size.height * 0.88f
            )
            lineTo(this@Canvas.size.width * 0.65f, this@Canvas.size.height * 0.88f)
            quadraticTo(
                this@Canvas.size.width * 0.70f,
                this@Canvas.size.height * 0.88f,
                this@Canvas.size.width * 0.71f,
                this@Canvas.size.height * 0.84f
            )
            lineTo(this@Canvas.size.width * 0.76f, this@Canvas.size.height * 0.28f)
        }
        drawPath(
            path = body,
            color = tint,
            style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        // Two quiet vertical slats
        drawLine(
            color = tint,
            start = Offset(this.size.width * 0.42f, this.size.height * 0.43f),
            end = Offset(this.size.width * 0.43f, this.size.height * 0.72f),
            strokeWidth = sw * 0.9f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(this.size.width * 0.58f, this.size.height * 0.43f),
            end = Offset(this.size.width * 0.57f, this.size.height * 0.72f),
            strokeWidth = sw * 0.9f,
            cap = StrokeCap.Round
        )
    }
}
