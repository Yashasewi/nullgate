package dev.nullgate.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.nullgate.app.state.HourlyTrafficPoint
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

/**
 * Swiss Privacy-Vault 24-hour stacked DNS traffic chart:
 * Flat precision vertical stacked bars in NetShield Emerald (Blocked),
 * Vault Violet (Cached), and quiet Slate-Charcoal (Forwarded).
 */
@Composable
fun TrafficSparklineChart(
    points: List<HourlyTrafficPoint>,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val peak = points.maxByOrNull { it.total }
    val peakTotal = (peak?.total ?: 1L).coerceAtLeast(1L)

    VaultCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "24-HOUR DNS ACTIVITY",
                    style = NullgateTextStyles.Eyebrow,
                    color = colors.textMuted
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Local cache & tracker suppression",
                    style = NullgateTextStyles.Caption,
                    color = colors.textSecondary
                )
            }

            if (peak != null) {
                Text(
                    text = "Peak %02d:00 · %,d".format(peak.hour, peak.total),
                    style = NullgateTextStyles.CaptionTnum,
                    color = colors.textSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceSubtle)
                .border(1.dp, colors.hairline, RoundedCornerShape(14.dp))
                .padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(82.dp)
            ) {
                val w = size.width
                val h = size.height

                listOf(0.0f, 0.5f, 1.0f).forEach { frac ->
                    val y = h * frac
                    drawLine(
                        color = colors.hairline.copy(alpha = 0.65f),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                if (points.isEmpty()) return@Canvas
                val n = points.size
                val slotW = w / n.toFloat()
                val barW = (slotW * 0.58f).coerceAtLeast(3.5.dp.toPx())
                val gapV = 1.6.dp.toPx()
                val corner = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())

                points.forEachIndexed { idx, pt ->
                    val x = idx * slotW + (slotW - barW) / 2f
                    val totalH = (pt.total.toFloat() / peakTotal.toFloat()) * (h - 4.dp.toPx())
                    if (totalH <= 1f) return@forEachIndexed

                    val allowedH = (pt.allowed.toFloat() / pt.total.coerceAtLeast(1L)) * totalH
                    val cachedH = (pt.cached.toFloat() / pt.total.coerceAtLeast(1L)) * totalH
                    val blockedH = (pt.blocked.toFloat() / pt.total.coerceAtLeast(1L)) * totalH

                    var cursorY = h

                    if (allowedH > 1f) {
                        val segH = allowedH.coerceAtLeast(2.5.dp.toPx())
                        drawRoundRect(
                            color = colors.chartForwarded,
                            topLeft = Offset(x, cursorY - segH),
                            size = Size(barW, segH),
                            cornerRadius = corner
                        )
                        cursorY -= segH + gapV
                    }

                    if (cachedH > 1f) {
                        val segH = (cachedH - gapV).coerceAtLeast(2.5.dp.toPx())
                        drawRoundRect(
                            color = colors.vaultViolet,
                            topLeft = Offset(x, (cursorY - segH).coerceAtLeast(0f)),
                            size = Size(barW, segH),
                            cornerRadius = corner
                        )
                        cursorY -= segH + gapV
                    }

                    if (blockedH > 1f) {
                        val segH = (blockedH - gapV).coerceAtLeast(2.5.dp.toPx())
                        drawRoundRect(
                            color = colors.emeraldInk,
                            topLeft = Offset(x, (cursorY - segH).coerceAtLeast(0f)),
                            size = Size(barW, segH),
                            cornerRadius = corner
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf("00:00", "06:00", "12:00", "18:00", "Now").forEach { tick ->
                Text(
                    text = tick,
                    style = NullgateTextStyles.CaptionTnum,
                    color = colors.textMuted
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ChartLegendDot(colors.emeraldInk, "Blocked")
            ChartLegendDot(colors.vaultViolet, "Cached")
            ChartLegendDot(colors.chartForwarded, "Forwarded")
        }
    }
}

@Composable
private fun ChartLegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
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
