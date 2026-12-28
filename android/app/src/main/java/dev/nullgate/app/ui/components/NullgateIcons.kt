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

/**
 * Minimal Swiss Nullgate Ø portal mark (Vault Violet + NetShield Emerald).
 */
@Composable
fun NullgateMark(
    gateStatus: GateStatus,
    modifier: Modifier = Modifier,
    size: Dp = 26.dp
) {
    val colors = NullgateTheme.colors
    val primaryArc = when (gateStatus) {
        GateStatus.ARMED -> colors.vaultViolet
        GateStatus.PAUSED -> colors.amber
        GateStatus.OFF -> colors.textMuted
    }
    val secondaryArc = when (gateStatus) {
        GateStatus.ARMED -> colors.emeraldInk
        GateStatus.PAUSED -> colors.vaultViolet
        GateStatus.OFF -> colors.hairline
    }

    Canvas(modifier = modifier.size(size)) {
        val stroke = Stroke(width = this.size.minDimension * 0.105f, cap = StrokeCap.Round)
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
        val barStroke = this.size.minDimension * 0.09f
        val barColor = colors.textPrimary
        drawCircle(
            color = barColor,
            radius = this.size.minDimension * 0.165f,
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

// =============================================================================
// Material 3 Expressive × Swiss Precision Navigation Icons (Vault Violet active)
// =============================================================================

@Composable
fun GateNavIcon(active: Boolean, modifier: Modifier = Modifier) {
    val colors = NullgateTheme.colors
    val tint = if (active) colors.vaultVioletInk else colors.textMuted
    val inner = if (active) colors.surface else colors.surface
    Canvas(modifier = modifier.size(20.dp)) {
        val sw = 1.9.dp.toPx()
        val path = Path().apply {
            moveTo(size.width * 0.50f, size.height * 0.08f)
            lineTo(size.width * 0.85f, size.height * 0.24f)
            lineTo(size.width * 0.83f, size.height * 0.55f)
            quadraticTo(size.width * 0.78f, size.height * 0.82f, size.width * 0.50f, size.height * 0.92f)
            quadraticTo(size.width * 0.22f, size.height * 0.82f, size.width * 0.17f, size.height * 0.55f)
            lineTo(size.width * 0.15f, size.height * 0.24f)
            close()
        }
        if (active) {
            drawPath(path, color = tint)
            drawCircle(
                color = inner,
                radius = size.minDimension * 0.15f,
                center = Offset(size.width * 0.50f, size.height * 0.50f),
                style = Stroke(width = 1.8.dp.toPx())
            )
            drawLine(
                color = inner,
                start = Offset(size.width * 0.37f, size.height * 0.63f),
                end = Offset(size.width * 0.63f, size.height * 0.37f),
                strokeWidth = 1.8.dp.toPx(),
                cap = StrokeCap.Round
            )
        } else {
            drawPath(path, color = tint, style = Stroke(width = sw, join = StrokeJoin.Round))
            drawCircle(
                color = tint,
                radius = size.minDimension * 0.13f,
                center = Offset(size.width * 0.50f, size.height * 0.50f),
                style = Stroke(width = 1.6.dp.toPx())
            )
        }
    }
}

@Composable
fun ActivityNavIcon(active: Boolean, modifier: Modifier = Modifier) {
    val colors = NullgateTheme.colors
    val tint = if (active) colors.vaultVioletInk else colors.textMuted
    Canvas(modifier = modifier.size(20.dp)) {
        val sw = if (active) 2.2.dp.toPx() else 1.8.dp.toPx()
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
    val tint = if (active) colors.vaultVioletInk else colors.textMuted
    Canvas(modifier = modifier.size(20.dp)) {
        val sw = if (active) 2.1.dp.toPx() else 1.8.dp.toPx()
        val ys = listOf(0.24f, 0.50f, 0.76f)
        ys.forEachIndexed { idx, frac ->
            val y = size.height * frac
            val xEnd = if (idx == 1) 0.76f else 0.88f
            drawCircle(color = tint, radius = 2.dp.toPx(), center = Offset(size.width * 0.16f, y))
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
    val tint = if (active) colors.vaultVioletInk else colors.textMuted
    Canvas(modifier = modifier.size(20.dp)) {
        val barW = 3.8.dp.toPx()
        val corner = CornerRadius(2.dp.toPx())
        val bottom = size.height * 0.86f
        drawRoundRect(
            color = tint,
            topLeft = Offset(size.width * 0.14f, size.height * 0.48f),
            size = Size(barW, bottom - size.height * 0.48f),
            cornerRadius = corner
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(size.width * 0.41f, size.height * 0.18f),
            size = Size(barW, bottom - size.height * 0.18f),
            cornerRadius = corner
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(size.width * 0.68f, size.height * 0.34f),
            size = Size(barW, bottom - size.height * 0.34f),
            cornerRadius = corner
        )
    }
}

@Composable
fun SettingsNavIcon(active: Boolean, modifier: Modifier = Modifier) {
    val colors = NullgateTheme.colors
    val tint = if (active) colors.vaultVioletInk else colors.textMuted
    Canvas(modifier = modifier.size(20.dp)) {
        val sw = if (active) 2.0.dp.toPx() else 1.7.dp.toPx()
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
                radius = 2.8.dp.toPx(),
                center = Offset(size.width * knobX, y)
            )
        }
    }
}

// =============================================================================
// Minimal Swiss Utility Glyphs
// =============================================================================

@Composable
fun PrivacyEyeIcon(
    blurred: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(16.dp)) {
        val sw = 1.7.dp.toPx()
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
    Canvas(modifier = modifier.size(16.dp)) {
        val sw = 1.8.dp.toPx()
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
    Canvas(modifier = modifier.size(15.dp)) {
        val sw = 1.8.dp.toPx()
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
    Canvas(modifier = modifier.size(18.dp)) {
        val sw = 1.8.dp.toPx()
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
            radius = 1.2.dp.toPx(),
            center = Offset(size.width * 0.50f, size.height * 0.73f)
        )
    }
}

@Composable
fun CopyGlyphIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(15.dp)) {
        val sw = 1.7.dp.toPx()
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
