package dev.nullgate.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.nullgate.app.ui.theme.NullgateRadii
import dev.nullgate.app.ui.theme.NullgateSpacing
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

/**
 * Consistent compact relative timestamp formatting across Activity and Lists.
 */
internal fun formatRelativeTimeCompact(
    timestampMs: Long,
    fallbackLabel: String = "",
    nowMs: Long = System.currentTimeMillis()
): String {
    if (timestampMs <= 0L) return fallbackLabel
    val elapsedSec = ((nowMs - timestampMs) / 1_000L).coerceAtLeast(0L)
    return when {
        elapsedSec < 60L -> "Just now"
        elapsedSec < 3_600L -> "${elapsedSec / 60L}m ago"
        elapsedSec < 86_400L -> "${elapsedSec / 3_600L}h ago"
        else -> "${elapsedSec / 86_400L}d ago"
    }
}

/**
 * Consistent compact duration formatting for DNS TTL and cache timers.
 */
internal fun formatDurationCompact(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    return when {
        safe >= 3_600 && safe % 3_600 == 0 -> "${safe / 3_600}h"
        safe >= 60 && safe % 60 == 0 -> "${safe / 60}m"
        else -> "${safe}s"
    }
}

/**
 * Whisper-thin `0.5.dp` horizontal hairline divider for open-canvas layouts.
 */
@Composable
fun CalmHairline(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier.fillMaxWidth(),
        thickness = 0.5.dp,
        color = NullgateTheme.colors.divider
    )
}

/**
 * Shared main-tab header guaranteeing identical `(24.dp, 18.dp)` title coordinates across
 * Activity, Lists, and Settings, with optional subtitle and right-aligned circular icon actions.
 */
@Composable
fun CalmTabHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    subtitleColor: Color = NullgateTheme.colors.textSecondary,
    subtitleTnum: Boolean = false,
    horizontalPadding: Dp = NullgateSpacing.Lg,
    bottomPadding: Dp = NullgateSpacing.Md,
    actions: (@Composable RowScope.() -> Unit)? = null
) {
    val colors = NullgateTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = horizontalPadding,
                end = horizontalPadding,
                top = 18.dp,
                bottom = bottomPadding
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = if (actions != null) NullgateSpacing.Sm else 0.dp)
        ) {
            Text(
                text = title,
                style = NullgateTextStyles.ScreenTitle,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(NullgateSpacing.Xxs))
                Text(
                    text = subtitle,
                    style = if (subtitleTnum) NullgateTextStyles.CaptionTnum else NullgateTextStyles.Caption,
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (actions != null) {
            Row(
                modifier = Modifier.offset(x = 4.dp, y = (-7).dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = actions
            )
        }
    }
}

/**
 * Shared pinned top bar for secondary screens (`Today's summary`, `App exceptions`) with a
 * pixel-flush 48.dp back chevron, unified 18.sp title, optional subtitle, and optional text action.
 */
@Composable
fun CalmSubscreenTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailingActionLabel: String? = null,
    onTrailingAction: (() -> Unit)? = null
) {
    val colors = NullgateTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = NullgateSpacing.Lg,
                end = NullgateSpacing.Lg,
                top = NullgateSpacing.Sm,
                bottom = NullgateSpacing.Sm
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = if (trailingActionLabel != null) NullgateSpacing.Sm else 0.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .offset(x = (-20).dp)
                    .size(48.dp)
                    .clip(CircleShape)
                    .semantics { contentDescription = "Back" }
                    .clickable(role = Role.Button, onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                BackChevronIcon(tint = colors.textPrimary)
            }
            Column(
                modifier = Modifier
                    .offset(x = (-14).dp)
                    .weight(1f)
            ) {
                Text(
                    text = title,
                    style = NullgateTextStyles.TopBarTitle,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = NullgateTextStyles.CaptionTnum,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (trailingActionLabel != null && onTrailingAction != null) {
            Box(
                modifier = Modifier
                    .offset(x = 8.dp)
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(NullgateRadii.ActionShape)
                    .clickable(role = Role.Button, onClick = onTrailingAction)
                    .padding(horizontal = NullgateSpacing.Xs),
                contentAlignment = Alignment.CenterEnd
            ) {
                Text(
                    text = trailingActionLabel,
                    style = NullgateTextStyles.ButtonSmall,
                    color = colors.textSecondary,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Shared borderless rounded search input (`>= 48.dp`) with full-bar tap-to-focus and consistent
 * cursor tint across Activity and Apps screens.
 */
@Composable
fun CalmSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    contentDescription: String,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    autoCorrectEnabled: Boolean = true,
    clearFocusOnClear: Boolean = false
) {
    val colors = NullgateTheme.colors
    val focusRequester = remember { FocusRequester() }
    val barInteraction = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(NullgateRadii.FieldShape)
            .background(colors.surfaceSubtle)
            .clickable(
                interactionSource = barInteraction,
                indication = null
            ) { focusRequester.requestFocus() }
            .padding(start = 14.dp, end = NullgateSpacing.Xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SearchGlyphIcon(tint = colors.textMuted)
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = NullgateSpacing.Sm)
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = NullgateTextStyles.BodySmall,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = NullgateTextStyles.BodySmall.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.textPrimary),
                keyboardOptions = KeyboardOptions(
                    keyboardType = keyboardType,
                    autoCorrectEnabled = autoCorrectEnabled,
                    imeAction = ImeAction.Search
                ),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .semantics { this.contentDescription = contentDescription }
            )
        }
        if (value.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(NullgateRadii.ActionShape)
                    .clickable(role = Role.Button) {
                        onValueChange("")
                        if (clearFocusOnClear) onSearch()
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Clear",
                    style = NullgateTextStyles.ButtonSmall,
                    color = colors.textSecondary
                )
            }
        }
    }
}

/**
 * Shared borderless filter chip (`>= 48.dp` touch target) used identically on Activity and Lists.
 */
@Composable
fun CalmFilterChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(CircleShape)
            .semantics { selected = isSelected }
            .clickable(role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(if (isSelected) colors.textPrimary else colors.surfaceSubtle)
                .padding(horizontal = NullgateSpacing.Md, vertical = NullgateSpacing.Xs),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = NullgateTextStyles.ButtonSmall,
                color = if (isSelected) colors.canvas else colors.textSecondary,
                maxLines = 1
            )
        }
    }
}

/**
 * Unified borderless stepper capsule matching `CalmSegmentedControl`'s surface language,
 * replacing stacked individual bordered circle buttons.
 */
@Composable
fun CalmStepper(
    label: String,
    valueText: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val haptic = LocalHapticFeedback.current
    val decInteraction = remember { MutableInteractionSource() }
    val incInteraction = remember { MutableInteractionSource() }
    val decHovered by decInteraction.collectIsHoveredAsState()
    val incHovered by incInteraction.collectIsHoveredAsState()
    val decPressed by decInteraction.collectIsPressedAsState()
    val incPressed by incInteraction.collectIsPressedAsState()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .padding(vertical = NullgateSpacing.Xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = NullgateTextStyles.RowTitle,
            color = colors.textPrimary,
            modifier = Modifier
                .weight(1f)
                .padding(end = NullgateSpacing.Sm),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Row(
            modifier = Modifier
                .clip(NullgateRadii.SegmentShape)
                .background(colors.surfaceSubtle)
                .padding(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 44.dp, height = 42.dp)
                    .clip(NullgateRadii.SegmentInnerShape)
                    .background(
                        if (decPressed || decHovered) colors.surfaceElevated else Color.Transparent
                    )
                    .hoverable(decInteraction)
                    .semantics { contentDescription = "Decrease $label" }
                    .clickable(
                        interactionSource = decInteraction,
                        indication = null,
                        role = Role.Button
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDecrement()
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "−",
                    style = NullgateTextStyles.Button,
                    color = colors.textPrimary
                )
            }

            Text(
                text = valueText,
                style = NullgateTextStyles.CaptionTnum,
                color = colors.textPrimary,
                modifier = Modifier.width(48.dp),
                textAlign = TextAlign.Center,
                maxLines = 1
            )

            Box(
                modifier = Modifier
                    .size(width = 44.dp, height = 42.dp)
                    .clip(NullgateRadii.SegmentInnerShape)
                    .background(
                        if (incPressed || incHovered) colors.surfaceElevated else Color.Transparent
                    )
                    .hoverable(incInteraction)
                    .semantics { contentDescription = "Increase $label" }
                    .clickable(
                        interactionSource = incInteraction,
                        indication = null,
                        role = Role.Button
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onIncrement()
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "+",
                    style = NullgateTextStyles.Button,
                    color = colors.textPrimary
                )
            }
        }
    }
}

/**
 * Calm tactile pill button with >= 48dp touch height, subtle haptic detent, hover & press feedback.
 */
@Composable
fun CalmPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = NullgateTheme.colors.surfaceSubtle,
    borderColor: Color? = null,
    contentColor: Color = NullgateTheme.colors.textPrimary,
    height: Dp = 48.dp,
    horizontalPadding: Dp = 24.dp,
    textStyle: TextStyle = NullgateTextStyles.Button,
    contentDescription: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()
    val haptic = LocalHapticFeedback.current

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .height(height)
            .alpha(
                when {
                    pressed -> 0.82f
                    hovered -> 0.92f
                    else -> 1f
                }
            )
            .clip(CircleShape)
            .background(containerColor)
            .then(
                if (borderColor != null) Modifier.border(1.dp, borderColor, CircleShape)
                else Modifier
            )
            .hoverable(interactionSource)
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                }
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            )
            .padding(horizontal = horizontalPadding),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = textStyle,
            color = contentColor,
            maxLines = 1
        )
    }
}

/**
 * Clean minimal segmented pill control supporting nullable selection (`selected: T?`)
 * and complete TalkBack `selected` semantics with >= 48dp vertical touch target.
 */
@Composable
fun <T> CalmSegmentedControl(
    options: List<T>,
    selected: T?,
    labelFor: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val activeFill = if (colors.isDark) Color(0xFF2D2D3F) else Color.White
    val activeBorder = if (colors.isDark) Color(0xFF42425C) else colors.divider

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(NullgateRadii.SegmentShape)
            .background(colors.surfaceSubtle)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEach { option ->
            val isSelected = selected != null && option == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(NullgateRadii.SegmentInnerShape)
                    .background(if (isSelected) activeFill else Color.Transparent)
                    .then(
                        if (isSelected) {
                            Modifier.border(
                                width = if (colors.isDark) 0.75.dp else 0.5.dp,
                                color = activeBorder,
                                shape = NullgateRadii.SegmentInnerShape
                            )
                        } else {
                            Modifier
                        }
                    )
                    .semantics { this.selected = isSelected }
                    .clickable(role = Role.Tab) { onSelect(option) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = labelFor(option),
                    style = NullgateTextStyles.ButtonSmall.copy(
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    color = if (isSelected) colors.textPrimary else colors.textSecondary,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Sleek pure-Compose 44x26dp capsule switch that complements typography rather than hijacking focus.
 * Pass `onCheckedChange = null` when embedded inside a full-row `Modifier.toggleable(...)` so
 * TalkBack announces the entire row + switch as a single accessible unit.
 */
@Composable
fun CalmSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 21.dp else 4.dp,
        animationSpec = tween(durationMillis = 160),
        label = "CalmSwitchThumb"
    )
    val thumbSize = if (checked) 20.dp else 18.dp
    val trackFill = if (checked) colors.emerald else colors.surfaceSubtle
    val thumbColor = when {
        checked && colors.isDark -> colors.canvas
        checked -> Color.White
        else -> colors.controlOutline
    }

    val interactiveMod = if (onCheckedChange != null) {
        Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
    } else {
        Modifier
    }

    Box(
        modifier = modifier.then(interactiveMod),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = 44.dp, height = 26.dp)
                .clip(CircleShape)
                .background(trackFill)
                .then(
                    if (!checked) Modifier.border(1.5.dp, colors.controlOutline, CircleShape)
                    else Modifier
                ),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(thumbSize)
                    .clip(CircleShape)
                    .background(thumbColor)
            )
        }
    }
}

/**
 * Clean minimal circular radio button indicator with WCAG-verified `controlOutline`.
 */
@Composable
fun CalmRadioIndicator(
    selected: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    Box(
        modifier = modifier
            .size(20.dp)
            .clip(CircleShape)
            .border(
                width = if (selected) 1.75.dp else 1.5.dp,
                color = if (selected) colors.emerald else colors.controlOutline,
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(colors.emerald)
            )
        }
    }
}

/**
 * Lightweight pure-Compose rotating arc spinner that matches Nullgate's calm geometry.
 */
@Composable
fun CalmLoadingSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    strokeWidth: Dp = 2.dp,
    color: Color = NullgateTheme.colors.emerald,
    trackColor: Color = NullgateTheme.colors.divider
) {
    val infinite = rememberInfiniteTransition(label = "CalmSpinner")
    val angle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "CalmSpinnerAngle"
    )

    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidth.toPx()
        val inset = sw / 2f
        val arcSize = Size(this.size.width - sw, this.size.height - sw)
        val topLeft = Offset(inset, inset)
        drawArc(
            color = trackColor,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = sw, cap = StrokeCap.Round)
        )
        drawArc(
            color = color,
            startAngle = angle - 90f,
            sweepAngle = 105f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = sw, cap = StrokeCap.Round)
        )
    }
}

/**
 * Calm rounded linear progress track supporting both determinate (0f..1f) and
 * smooth indeterminate sweep (progress == null) states.
 */
@Composable
fun CalmProgressBar(
    progress: Float?,
    modifier: Modifier = Modifier,
    height: Dp = 4.dp,
    color: Color = NullgateTheme.colors.emerald,
    trackColor: Color = NullgateTheme.colors.divider
) {
    val animatedProgress by animateFloatAsState(
        targetValue = (progress ?: 0f).coerceIn(0.04f, 1f),
        animationSpec = tween(durationMillis = 260),
        label = "CalmProgressValue"
    )
    val sweepFraction = if (progress == null) {
        val infinite = rememberInfiniteTransition(label = "CalmProgressSweep")
        val offset by infinite.animateFloat(
            initialValue = -0.35f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1250, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "CalmProgressOffset"
        )
        offset
    } else {
        0f
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
    ) {
        val r = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(
            color = trackColor,
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = r
        )
        if (progress != null) {
            drawRoundRect(
                color = color,
                topLeft = Offset.Zero,
                size = Size(size.width * animatedProgress, size.height),
                cornerRadius = r
            )
        } else {
            val segWidth = size.width * 0.36f
            val startX = (sweepFraction * size.width).coerceAtLeast(0f)
            val endX = ((sweepFraction * size.width) + segWidth).coerceAtMost(size.width)
            val w = (endX - startX).coerceAtLeast(0f)
            if (w > 0f) {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(startX, 0f),
                    size = Size(w, size.height),
                    cornerRadius = r
                )
            }
        }
    }
}
