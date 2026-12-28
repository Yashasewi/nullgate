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

/**
 * Quiet open-canvas 24-hour activity sparkline with unified app-wide color semantics:
 * Blocked = Coral (`colors.coral`), Allowed = Muted Slate (`colors.chartMuted`).
 */
@Composable
fun TrafficSparklineChart(
    points: List<HourlyTrafficPoint>,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val peakTotal = (points.maxOfOrNull { it.total } ?: 1L).coerceAtLeast(1L)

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

            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SparklineLegendDot(colors.coral, "Blocked")
                SparklineLegendDot(colors.chartMuted, "Allowed")
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        val totalBlocked = points.sumOf { it.blocked }
        val totalAllowed = points.sumOf { it.cached + it.allowed }
        val chartSummary = "Last 24 hours activity chart: $totalBlocked blocked, $totalAllowed allowed across ${points.size} hours"

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .semantics { contentDescription = chartSummary }
        ) {
            val w = size.width
            val h = size.height
            val baselineY = h - 1.dp.toPx()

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
            val usableH = baselineY - 4.dp.toPx()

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
            listOf("00:00", "12:00", "Now").forEach { label ->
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
