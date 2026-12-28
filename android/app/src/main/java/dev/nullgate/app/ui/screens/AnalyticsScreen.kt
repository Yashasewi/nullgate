package dev.nullgate.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nullgate.app.data.SampleTelemetry
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.ui.components.BackChevronIcon
import dev.nullgate.app.ui.components.CalmHairline
import dev.nullgate.app.ui.components.TrafficSparklineChart
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

/**
 * Calm 1-Tap Detail View: Today's summary.
 * Open hero stat (NO boxed card), quiet 24-hour activity sparkline, hairline-divided top 5 blocked domains.
 */
@Composable
fun AnalyticsScreen(
    state: NullgateUiState,
    onBack: () -> Unit,
    onCopyRedactedSummary: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val localTotal = state.localHandledCount

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 36.dp)
    ) {
        // Clean top bar: back icon + Today's summary + quiet Copy text button
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .semantics { contentDescription = "Back" }
                            .clickable(role = Role.Button, onClick = onBack),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        BackChevronIcon(tint = colors.textPrimary)
                    }
                    Text(
                        text = "Today's summary",
                        style = NullgateTextStyles.TopBarTitle.copy(fontSize = 19.sp),
                        color = colors.textPrimary
                    )
                }

                Text(
                    text = "Copy",
                    style = NullgateTextStyles.Button.copy(fontSize = 14.5.sp),
                    color = colors.textSecondary,
                    modifier = Modifier
                        .clickable(onClick = onCopyRedactedSummary)
                        .padding(start = 12.dp, top = 8.dp, bottom = 8.dp)
                )
            }
        }

        // Open hero stat (NO boxed card)
        item {
            Spacer(modifier = Modifier.height(28.dp))

            Text(
                text = "%,d".format(state.radioWakeupsSaved),
                style = NullgateTextStyles.HeroStat,
                color = colors.emerald
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Radio wakeups avoided today",
                style = NullgateTextStyles.TopBarTitle,
                color = colors.textPrimary
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "%,d of %,d lookups were answered directly on your phone.".format(
                    localTotal,
                    state.totalQueries
                ),
                style = NullgateTextStyles.Body,
                color = colors.textSecondary
            )
        }

        // Quiet 24-hour activity sparkline (NO outer card border)
        item {
            Spacer(modifier = Modifier.height(30.dp))
            CalmHairline()
            Spacer(modifier = Modifier.height(26.dp))

            TrafficSparklineChart(points = state.hourly24h)
        }

        // Hairline-divided Top blocked domains (top 5, plain right-aligned count, NO badges)
        item {
            Spacer(modifier = Modifier.height(30.dp))
            CalmHairline()
            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "Top blocked domains",
                style = NullgateTextStyles.SectionTitle,
                color = colors.textSecondary
            )

            Spacer(modifier = Modifier.height(10.dp))

            state.topBlockedDomains.take(5).forEachIndexed { idx, item ->
                if (idx > 0) {
                    CalmHairline()
                }
                val displayDomain = if (state.config.privacyBlur) {
                    SampleTelemetry.redactDomain(item.domain)
                } else {
                    item.domain
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = displayDomain,
                        style = NullgateTextStyles.RowTitle,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 16.dp)
                    )
                    Text(
                        text = "%,d".format(item.hits),
                        style = NullgateTextStyles.CaptionTnum.copy(fontSize = 14.5.sp),
                        color = colors.textSecondary
                    )
                }
            }
        }
    }
}
