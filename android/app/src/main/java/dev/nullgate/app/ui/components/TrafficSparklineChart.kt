package dev.nullgate.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.nullgate.app.state.HourlyTrafficPoint
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun formatCompactAxisCount(value: Long): String = when {
    value >= 10_000L -> "%.0fk".format(value / 1000.0)
    value >= 1_000L -> "%.1fk".format(value / 1000.0)
    else -> value.toString()
}

internal fun localSparklineAxisLabels(nowMs: Long = System.currentTimeMillis()): List<String> {
    val fmt = SimpleDateFormat("HH:00", Locale.getDefault())
    val startMs = nowMs - 23L * 3_600_000L
    val midMs = nowMs - 12L * 3_600_000L
    return listOf(fmt.format(Date(startMs)), fmt.format(Date(midMs)), "Now")
}

/**
 * Quiet open-canvas 24-hour activity sparkline with local-timezone labels, subtle Y-axis scale,
 * and unified app-wide color semantics: Blocked = Coral (`colors.coral`), Allowed = Muted Slate.
 */
@Composable
fun TrafficSparklineChart(
    points: List<HourlyTrafficPoint>,
    modifier: Modifier = Modifier,
    nowMs: Long = System.currentTimeMillis()
) {
    val colors = NullgateTheme.colors
    val maxData = points.maxOfOrNull { it.total } ?: 0L
    val peakTotal = maxData.coerceAtLeast(1L)
    val axisLabels = remember(nowMs / 3_600_000L) { localSparklineAxisLabels(nowMs) }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Last 24 hours",
                style = NullgateTextStyles.SectionTitle,
                color = colors.textSecondary
            )

            if (maxData > 0L) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SparklineLegendDot(colors.coral, "Blocked")
                    SparklineLegendDot(colors.chartMuted, "Allowed")
                }
            }
        }

        if (maxData == 0L) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Hourly lookup volume will appear here while protection is on.",
                style = NullgateTextStyles.Caption,
                color = colors.textMuted
            )
            return
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "Peak ${formatCompactAxisCount(maxData)}/hr",
            style = NullgateTextStyles.CaptionTnum,
            color = colors.textMuted
        )
        Spacer(modifier = Modifier.height(4.dp))

        val totalBlocked = points.sumOf { it.blocked }
        val totalAllowed = points.sumOf { it.cached + it.allowed }
        val chartSummary = "Last 24 hours activity chart: $totalBlocked blocked, $totalAllowed allowed, peak $maxData per hour"

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .semantics { contentDescription = chartSummary }
        ) {
            val w = size.width
            val h = size.height
            val topY = 4.dp.toPx()
            val baselineY = h - 1.dp.toPx()
            val usableH = baselineY - topY
            val midY = topY + usableH * 0.5f

            // Quiet 100% peak guide, 50% scale guide, and 0% baseline
            drawLine(
                color = colors.divider.copy(alpha = 0.45f),
                start = Offset(0f, topY),
                end = Offset(w, topY),
                strokeWidth = 0.5.dp.toPx()
            )
            drawLine(
                color = colors.divider.copy(alpha = 0.55f),
                start = Offset(0f, midY),
                end = Offset(w, midY),
                strokeWidth = 0.5.dp.toPx()
            )
            drawLine(
                color = colors.divider,
                start = Offset(0f, baselineY),
                end = Offset(w, baselineY),
                strokeWidth = 0.5.dp.toPx()
            )

            if (points.isEmpty()) return@Canvas

            val n = points.size
            val slotW = w / n.toFloat()
            val barW = (slotW * 0.44f).coerceAtLeast(3.dp.toPx())
            val gapV = 1.5.dp.toPx()
            val radius = CornerRadius(barW / 2f, barW / 2f)

            points.forEachIndexed { idx, pt ->
                val x = idx * slotW + (slotW - barW) / 2f
                val totalH = (pt.total.toFloat() / peakTotal.toFloat()) * usableH
                if (totalH <= 1f) return@forEachIndexed

                val nonBlocked = pt.cached + pt.allowed
                val baseH = (nonBlocked.toFloat() / pt.total.coerceAtLeast(1L)) * totalH
                val blockedH = (pt.blocked.toFloat() / pt.total.coerceAtLeast(1L)) * totalH

                var cursorY = baselineY

                if (baseH > 1f) {
                    val segH = baseH.coerceAtLeast(2.dp.toPx())
                    drawRoundRect(
                        color = colors.chartMuted,
                        topLeft = Offset(x, cursorY - segH),
                        size = Size(barW, segH),
                        cornerRadius = radius
                    )
                    cursorY -= segH + gapV
                }

                if (blockedH > 1f) {
                    val segH = (blockedH - gapV).coerceAtLeast(2.dp.toPx())
                    drawRoundRect(
                        color = colors.coral,
                        topLeft = Offset(x, (cursorY - segH).coerceAtLeast(0f)),
                        size = Size(barW, segH),
                        cornerRadius = radius
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            axisLabels.forEach { label ->
                Text(
                    text = label,
                    style = NullgateTextStyles.CaptionTnum,
                    color = colors.textMuted
                )
            }
        }
    }
}

@Composable
private fun SparklineLegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = NullgateTextStyles.Caption,
            color = NullgateTheme.colors.textSecondary
        )
    }
}
