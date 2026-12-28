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

val InterFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold)
)

@Immutable
data class NullgateColorTokens(
    val isDark: Boolean,
    val bgCanvas: Color,
    val surface: Color,
    val surfaceCard: Color,
    val surfaceElevated: Color,
    val surfaceSubtle: Color,
    val hairline: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,

    // Vault Violet (Primary CTA / Active Accent)
    val vaultViolet: Color,
    val vaultVioletInk: Color,
    val vaultVioletSoft: Color,
    val onVaultViolet: Color,

    // NetShield Emerald (Protected Glow / Armed / Allow)
    val emerald: Color,
    val emeraldInk: Color,
    val emeraldGlow: Color,
    val emeraldSoft: Color,

    // Warm Amber (Paused / Private DNS Alert)
    val amber: Color,
    val amberInk: Color,
    val amberGlow: Color,
    val amberSoft: Color,
    val onAmber: Color,

    // Muted Crimson (Unprotected / Block / Error)
    val crimson: Color,
    val crimsonInk: Color,
    val crimsonGlow: Color,
    val crimsonSoft: Color,

    // Periwinkle Blue (Cache / Secondary Telemetry)
    val periwinkle: Color,
    val periwinkleInk: Color,
    val periwinkleSoft: Color,

    // Forwarded / Neutral Chart Bar
    val chartForwarded: Color
)

/**
 * Swiss Ink-Charcoal Dark Mode (Proton VPN v6 × Android 16 Material 3 Expressive)
 */
val DarkNullgateColors = NullgateColorTokens(
    isDark = true,
    bgCanvas = Color(0xFF16151E),
    surface = Color(0xFF1C1B24),
    surfaceCard = Color(0xFF24232F),
    surfaceElevated = Color(0xFF2E2C3B),
    surfaceSubtle = Color(0xFF1B1A24),
    hairline = Color(0xFF363447),
    textPrimary = Color(0xFFF6F5FA),
    textSecondary = Color(0xFFB3B0C4),
    textMuted = Color(0xFF7B7791),

    vaultViolet = Color(0xFF6D4AFF),
    vaultVioletInk = Color(0xFF9A82FF),
    vaultVioletSoft = Color(0x2E6D4AFF), // 18%
    onVaultViolet = Color(0xFFFFFFFF),

    emerald = Color(0xFF2CFFCC),
    emeraldInk = Color(0xFF26E8B8),
    emeraldGlow = Color(0x2E2CFFCC), // 18%
    emeraldSoft = Color(0x2126E8B8), // 13%

    amber = Color(0xFFFFB84D),
    amberInk = Color(0xFFFFB84D),
    amberGlow = Color(0x29FFB84D), // 16%
    amberSoft = Color(0x21FFB84D), // 13%
    onAmber = Color(0xFF241704),

    crimson = Color(0xFFF45B69),
    crimsonInk = Color(0xFFF45B69),
    crimsonGlow = Color(0x24F45B69), // 14%
    crimsonSoft = Color(0x21F45B69), // 13%

    periwinkle = Color(0xFF5C8DFF),
    periwinkleInk = Color(0xFF7EA6FF),
    periwinkleSoft = Color(0x245C8DFF),

    chartForwarded = Color(0xFF454259)
)

/**
 * Swiss Alabaster Light Mode (Proton VPN v6 × Android 16 Material 3 Expressive)
 */
val LightNullgateColors = NullgateColorTokens(
    isDark = false,
    bgCanvas = Color(0xFFF5F4FA),
    surface = Color(0xFFFFFFFF),
    surfaceCard = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFECEAF5),
    surfaceSubtle = Color(0xFFF0EEF7),
    hairline = Color(0xFFE1DDEE),
    textPrimary = Color(0xFF181722),
    textSecondary = Color(0xFF57546B),
    textMuted = Color(0xFF858199),

    vaultViolet = Color(0xFF6D4AFF),
    vaultVioletInk = Color(0xFF5A36F2),
    vaultVioletSoft = Color(0x1F6D4AFF), // 12%
    onVaultViolet = Color(0xFFFFFFFF),

    emerald = Color(0xFF14C99E),
    emeraldInk = Color(0xFF0B8A6A),
    emeraldGlow = Color(0x2914C99E), // 16%
    emeraldSoft = Color(0x1C0B8A6A), // 11%

    amber = Color(0xFFE69924),
    amberInk = Color(0xFFB56800),
    amberGlow = Color(0x2EFFB84D), // 18%
    amberSoft = Color(0x1FE69924),
    onAmber = Color(0xFF241704),

    crimson = Color(0xFFE04555),
    crimsonInk = Color(0xFFC92A3A),
    crimsonGlow = Color(0x21F45B69),
    crimsonSoft = Color(0x1AE04555),

    periwinkle = Color(0xFF4878F5),
    periwinkleInk = Color(0xFF2C5CE6),
    periwinkleSoft = Color(0x1C4878F5),

    chartForwarded = Color(0xFFC8C4DB)
)

object NullgateRadii {
    val Card = 18.dp
    val Button = 14.dp
    val Pill = 999.dp
    val Banner = 16.dp
    val Chip = 10.dp

    val CardShape = RoundedCornerShape(Card)
    val ButtonShape = RoundedCornerShape(Button)
    val PillShape = RoundedCornerShape(Pill)
    val BannerShape = RoundedCornerShape(Banner)
    val ChipShape = RoundedCornerShape(Chip)
}

object NullgateTextStyles {
    val DisplayStatus = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 31.sp,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = "tnum"
    )
    val HeroMetric = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.6).sp,
        fontFeatureSettings = "tnum"
    )
    val MetricValue = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.4).sp,
        fontFeatureSettings = "tnum"
    )
    val ScreenTitle = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 27.sp,
        letterSpacing = (-0.5).sp
    )
    val SectionTitle = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.2).sp
    )
    val Eyebrow = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.6.sp
    )
    val Button = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp
    )
    val ButtonSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.sp
    )
    val Body = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 19.sp
    )
    val BodyStrong = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        letterSpacing = (-0.1).sp
    )
    val Domain = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum"
    )
    val Caption = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
    val CaptionTnum = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum"
    )
    val Pill = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.1.sp,
        fontFeatureSettings = "tnum"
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
            primary = tokens.vaultViolet,
            onPrimary = tokens.onVaultViolet,
            secondary = tokens.emeraldInk,
            tertiary = tokens.periwinkle,
            background = tokens.bgCanvas,
            onBackground = tokens.textPrimary,
            surface = tokens.surfaceCard,
            onSurface = tokens.textPrimary,
            surfaceVariant = tokens.surfaceElevated,
            onSurfaceVariant = tokens.textSecondary,
            outline = tokens.hairline,
            error = tokens.crimson
        )
    } else {
        lightColorScheme(
            primary = tokens.vaultViolet,
            onPrimary = tokens.onVaultViolet,
            secondary = tokens.emeraldInk,
            tertiary = tokens.periwinkle,
            background = tokens.bgCanvas,
            onBackground = tokens.textPrimary,
            surface = tokens.surfaceCard,
            onSurface = tokens.textPrimary,
            surfaceVariant = tokens.surfaceElevated,
            onSurfaceVariant = tokens.textSecondary,
            outline = tokens.hairline,
            error = tokens.crimson
        )
    }

    val typography = Typography(
        headlineSmall = NullgateTextStyles.ScreenTitle,
        titleMedium = NullgateTextStyles.SectionTitle,
        bodyMedium = NullgateTextStyles.Body,
        labelMedium = NullgateTextStyles.CaptionTnum,
        labelSmall = NullgateTextStyles.Pill
    )

    CompositionLocalProvider(LocalNullgateColors provides tokens) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = typography,
            content = content
        )
    }
}
