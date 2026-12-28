package dev.nullgate.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.nullgate.app.state.GateStatus
import dev.nullgate.app.ui.theme.NullgateRadii
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

enum class ShieldState {
    PROTECTED,
    PAUSED,
    CONFLICT,
    UNPROTECTED
}

fun resolveShieldState(
    gateStatus: GateStatus,
    privateDnsConflict: Boolean,
    upstreamDegraded: Boolean
): ShieldState = when {
    gateStatus == GateStatus.PAUSED -> ShieldState.PAUSED
    privateDnsConflict || upstreamDegraded -> ShieldState.CONFLICT
    gateStatus == GateStatus.ARMED -> ShieldState.PROTECTED
    else -> ShieldState.UNPROTECTED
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
 * Calm tactile pill button with subtle haptic detent and press fade.
 */
@Composable
fun CalmPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = NullgateTheme.colors.surfaceSubtle,
    borderColor: Color? = null,
    contentColor: Color = NullgateTheme.colors.textPrimary,
    height: Dp = 44.dp,
    horizontalPadding: Dp = 22.dp,
    textStyle: TextStyle = NullgateTextStyles.Button
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    Box(
        modifier = modifier
            .height(height)
            .alpha(if (pressed) 0.82f else 1f)
            .clip(CircleShape)
            .background(containerColor)
            .then(
                if (borderColor != null) Modifier.border(1.dp, borderColor, CircleShape)
                else Modifier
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
 * Clean minimal 3-option segmented pill control (zero loud colors).
 */
@Composable
fun <T> CalmSegmentedControl(
    options: List<T>,
    selected: T,
    labelFor: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val activeFill = if (colors.isDark) colors.surfaceElevated else Color.White

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(NullgateRadii.SegmentShape)
            .background(colors.surfaceSubtle)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (isSelected) activeFill else Color.Transparent)
                    .then(
                        if (isSelected && !colors.isDark) {
                            Modifier.border(0.5.dp, colors.divider, RoundedCornerShape(9.dp))
                        } else {
                            Modifier
                        }
                    )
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
 * Minimal calm toggle switch tuned to Protected Emerald when enabled.
 */
@Composable
fun CalmSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = if (colors.isDark) colors.canvas else Color.White,
            checkedTrackColor = colors.emerald,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = colors.textMuted,
            uncheckedTrackColor = colors.surfaceSubtle,
            uncheckedBorderColor = colors.divider
        )
    )
}

/**
 * Clean minimal circular radio button indicator.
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
                width = if (selected) 1.75.dp else 1.25.dp,
                color = if (selected) colors.emerald else colors.divider,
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
