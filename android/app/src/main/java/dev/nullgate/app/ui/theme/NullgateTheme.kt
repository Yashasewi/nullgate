package dev.nullgate.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nullgate.app.R
import dev.nullgate.app.data.ThemeMode

val DmSansFontFamily = FontFamily(
    Font(R.font.dm_sans_regular, FontWeight.Normal),
    Font(R.font.dm_sans_medium, FontWeight.Medium),
    Font(R.font.dm_sans_semibold, FontWeight.SemiBold),
    Font(R.font.dm_sans_bold, FontWeight.Bold)
)

@Immutable
data class NullgateColorTokens(
    val isDark: Boolean,
    val canvas: Color,
    val surfaceSubtle: Color,
    val surfaceElevated: Color,
    val segmentActive: Color,
    val divider: Color,
    val controlOutline: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,

    // Protected / Active / Allow Emerald
    val emerald: Color,
    val emeraldGlow: Color,
    val emeraldSoft: Color,

    // Action Violet (primary CTA only when user needs to act)
    val violet: Color,
    val violetInk: Color,
    val violetSoft: Color,
    val onViolet: Color,

    // Paused / Alert Amber
    val amber: Color,
    val amberGlow: Color,
    val amberSoft: Color,

    // Blocked / Off Coral
    val coral: Color,
    val coralGlow: Color,
    val coralSoft: Color,

    // Quiet chart Allowed bar & legend dot
    val chartMuted: Color
)

/**
 * Quiet Obsidian — Radical Calm Dark Mode (WCAG AA Verified)
 */
val DarkNullgateColors = NullgateColorTokens(
    isDark = true,
    canvas = Color(0xFF121218),
    surfaceSubtle = Color(0xFF1A1A24),
    surfaceElevated = Color(0xFF232331),
    segmentActive = Color(0xFF2B2B3B),
    divider = Color(0xFF282836),
    controlOutline = Color(0xFF686882),
    textPrimary = Color(0xFFF5F5F8),
    textSecondary = Color(0xFFA8A8BE),
    textMuted = Color(0xFF8B8BA2),

    emerald = Color(0xFF2AE0B0),
    emeraldGlow = Color(0x262AE0B0), // 15% radial halo
    emeraldSoft = Color(0x1A2AE0B0),

    violet = Color(0xFF6E56CF),
    violetInk = Color(0xFF9F8DF0),
    violetSoft = Color(0x226E56CF),
    onViolet = Color(0xFFFFFFFF),

    amber = Color(0xFFF0AA4A),
    amberGlow = Color(0x26F0AA4A), // 15% warm amber halo
    amberSoft = Color(0x1AF0AA4A),

    coral = Color(0xFFE85C68),
    coralGlow = Color(0x20E85C68),
    coralSoft = Color(0x1AE85C68),

    chartMuted = Color(0xFF5F5F7A)
)

/**
 * Paper Mist — Radical Calm Light Mode (WCAG AA Verified)
 */
val LightNullgateColors = NullgateColorTokens(
    isDark = false,
    canvas = Color(0xFFFAFAFC),
    surfaceSubtle = Color(0xFFF1F1F6),
    surfaceElevated = Color(0xFFE8E8F0),
    segmentActive = Color(0xFFFFFFFF),
    divider = Color(0xFFDDDDE8),
    controlOutline = Color(0xFF7A7A90),
    textPrimary = Color(0xFF14141B),
    textSecondary = Color(0xFF4B4B5E),
    textMuted = Color(0xFF646478),

    emerald = Color(0xFF077D5E),
    emeraldGlow = Color(0x24077D5E), // ~14% radial halo
    emeraldSoft = Color(0x14077D5E),

    violet = Color(0xFF5B43C7),
    violetInk = Color(0xFF5B43C7),
    violetSoft = Color(0x165B43C7),
    onViolet = Color(0xFFFFFFFF),

    amber = Color(0xFF9A5A00),
    amberGlow = Color(0x22D98A1A),
    amberSoft = Color(0x14D98A1A),

    coral = Color(0xFFC5303F),
    coralGlow = Color(0x1CC5303F),
    coralSoft = Color(0x12C5303F),

    chartMuted = Color(0xFF8D8DA6)
)

object NullgateSpacing {
    val Xxs = 4.dp
    val Xs = 8.dp
    val Sm = 12.dp
    val Md = 16.dp
    val Lg = 24.dp
    val Xl = 32.dp
}

object NullgateRadii {
    val Modal = 20.dp
    val Notice = 16.dp
    val Field = 14.dp
    val Segment = 12.dp
    val SegmentInner = 9.dp
    val Action = 8.dp
    val Pill = 999.dp

    val ModalShape = RoundedCornerShape(Modal)
    val NoticeShape = RoundedCornerShape(Notice)
    val FieldShape = RoundedCornerShape(Field)
    val SegmentShape = RoundedCornerShape(Segment)
    val SegmentInnerShape = RoundedCornerShape(SegmentInner)
    val ActionShape = RoundedCornerShape(Action)
    val PillShape = RoundedCornerShape(Pill)
}

object NullgateTextStyles {
    val HeroStat = TextStyle(
        fontFamily = DmSansFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 40.sp,
        lineHeight = 46.sp,
        letterSpacing = (-1.1).sp,
        fontFeatureSettings = "tnum"
    )
    val DialTimer = TextStyle(
        fontFamily = DmSansFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.6).sp,
        fontFeatureSettings = "tnum"
    )
    val DisplayStatus = TextStyle(
        fontFamily = DmSansFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.6).sp,
        fontFeatureSettings = "tnum"
    )
    val ScreenTitle = TextStyle(
        fontFamily = DmSansFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.6).sp
    )
    val StatNumber = TextStyle(
        fontFamily = DmSansFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.6).sp,
        fontFeatureSettings = "tnum"
    )
    val TopBarTitle = TextStyle(
        fontFamily = DmSansFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.2).sp
    )
    val SectionTitle = TextStyle(
        fontFamily = DmSansFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = (-0.1).sp
    )
    val RowTitle = TextStyle(
        fontFamily = DmSansFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.1).sp
    )
    val RowTitleStrong = TextStyle(
        fontFamily = DmSansFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.1).sp
    )
    val Body = TextStyle(
        fontFamily = DmSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    )
    val BodySmall = TextStyle(
        fontFamily = DmSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp
    )
    val Button = TextStyle(
        fontFamily = DmSansFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.1).sp
    )
    val ButtonSmall = TextStyle(
        fontFamily = DmSansFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp
    )
    val Caption = TextStyle(
        fontFamily = DmSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    )
    val CaptionTnum = TextStyle(
        fontFamily = DmSansFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum"
    )
    val NavLabel = TextStyle(
        fontFamily = DmSansFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 14.sp
    )
}

val LocalNullgateColors = staticCompositionLocalOf { DarkNullgateColors }

object NullgateTheme {
    val colors: NullgateColorTokens
        @Composable
        get() = LocalNullgateColors.current
}

@Composable
fun NullgateTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val tokens = if (useDark) DarkNullgateColors else LightNullgateColors

    val materialScheme = if (useDark) {
        darkColorScheme(
            primary = tokens.violet,
            onPrimary = tokens.onViolet,
            secondary = tokens.emerald,
            background = tokens.canvas,
            onBackground = tokens.textPrimary,
            surface = tokens.surfaceSubtle,
            onSurface = tokens.textPrimary,
            surfaceVariant = tokens.surfaceElevated,
            onSurfaceVariant = tokens.textSecondary,
            outline = tokens.controlOutline,
            error = tokens.coral
        )
    } else {
        lightColorScheme(
            primary = tokens.violet,
            onPrimary = tokens.onViolet,
            secondary = tokens.emerald,
            background = tokens.canvas,
            onBackground = tokens.textPrimary,
            surface = tokens.surfaceSubtle,
            onSurface = tokens.textPrimary,
            surfaceVariant = tokens.surfaceElevated,
            onSurfaceVariant = tokens.textSecondary,
            outline = tokens.controlOutline,
            error = tokens.coral
        )
    }

    val typography = Typography(
        headlineSmall = NullgateTextStyles.ScreenTitle,
        titleMedium = NullgateTextStyles.SectionTitle,
        bodyMedium = NullgateTextStyles.Body,
        labelMedium = NullgateTextStyles.CaptionTnum,
        labelSmall = NullgateTextStyles.NavLabel
    )

    CompositionLocalProvider(LocalNullgateColors provides tokens) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = typography,
            content = content
        )
    }
}
