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
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.nullgate.app.R
import dev.nullgate.app.data.ThemeMode

val NunitoFontFamily = FontFamily(
    Font(R.font.nunito_medium, FontWeight.Medium),
    Font(R.font.nunito_semibold, FontWeight.SemiBold),
    Font(R.font.nunito_bold, FontWeight.Bold),
    Font(R.font.nunito_extrabold, FontWeight.ExtraBold),
    Font(R.font.nunito_black, FontWeight.Black)
)

@Immutable
data class NullgateColorTokens(
    val isDark: Boolean,
    val bgCanvas: Color,
    val surface: Color,
    val surfaceBase: Color,
    val surfaceElevated: Color,
    val surfaceSubtle: Color,
    val hairline: Color,
    val cardLip: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,

    // Feather Green (Armed / Primary CTA / Allow)
    val gateActive: Color,
    val gateActiveGloss: Color,
    val gateActiveLip: Color,
    val gateActiveContainer: Color,

    // Macaw Blue (Cached / Active Tab / Info)
    val gateCached: Color,
    val gateCachedGloss: Color,
    val gateCachedLip: Color,
    val gateCachedContainer: Color,

    // Fox Orange (Blocked / Paused / Streak)
    val gateBlocked: Color,
    val gateBlockedGloss: Color,
    val gateBlockedLip: Color,
    val gateBlockedContainer: Color,

    // Bee Gold (Milestones / Private DNS Warn / #1 Medal)
    val beeGold: Color,
    val beeGoldGloss: Color,
    val beeGoldLip: Color,
    val beeGoldContainer: Color,

    // Cardinal Red (Danger / Stop / Error)
    val gateDanger: Color,
    val gateDangerGloss: Color,
    val gateDangerLip: Color,
    val gateDangerContainer: Color,

    // Beetle Purple (Insights / Shield Rank / HaGeZi)
    val beetlePurple: Color,
    val beetlePurpleGloss: Color,
    val beetlePurpleLip: Color,
    val beetlePurpleContainer: Color,

    // Neutral tactile controls (Off / Secondary)
    val neutralFace: Color,
    val neutralLip: Color
)

/**
 * Duo Deep Slate (Official Duolingo Dark Mode Palette)
 */
val DarkNullgateColors = NullgateColorTokens(
    isDark = true,
    bgCanvas = Color(0xFF131F24),
    surface = Color(0xFF1B2A32),
    surfaceBase = Color(0xFF202F36),
    surfaceElevated = Color(0xFF263942),
    surfaceSubtle = Color(0xFF16242B),
    hairline = Color(0xFF37464F),
    cardLip = Color(0xFF101A1F),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFC5D3DB),
    textMuted = Color(0xFF7B939E),

    gateActive = Color(0xFF58CC02),
    gateActiveGloss = Color(0xFF89E219),
    gateActiveLip = Color(0xFF46A302),
    gateActiveContainer = Color(0xFF183319),

    gateCached = Color(0xFF1CB0F6),
    gateCachedGloss = Color(0xFF58CCFF),
    gateCachedLip = Color(0xFF1899D6),
    gateCachedContainer = Color(0xFF143142),

    gateBlocked = Color(0xFFFF9600),
    gateBlockedGloss = Color(0xFFFFB833),
    gateBlockedLip = Color(0xFFCC7800),
    gateBlockedContainer = Color(0xFF382711),

    beeGold = Color(0xFFFFC800),
    beeGoldGloss = Color(0xFFFFE066),
    beeGoldLip = Color(0xFFE5A400),
    beeGoldContainer = Color(0xFF362E11),

    gateDanger = Color(0xFFFF4B4B),
    gateDangerGloss = Color(0xFFFF7878),
    gateDangerLip = Color(0xFFD33131),
    gateDangerContainer = Color(0xFF3B1B20),

    beetlePurple = Color(0xFFCE82FF),
    beetlePurpleGloss = Color(0xFFE2B3FF),
    beetlePurpleLip = Color(0xFFA55EEA),
    beetlePurpleContainer = Color(0xFF2D213D),

    neutralFace = Color(0xFF263942),
    neutralLip = Color(0xFF16242B)
)

/**
 * Duo Snow & Polar (Official Duolingo Light Mode Palette)
 */
val LightNullgateColors = NullgateColorTokens(
    isDark = false,
    bgCanvas = Color(0xFFFFFFFF),
    surface = Color(0xFFF7F7F7),
    surfaceBase = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFF7F7F7),
    surfaceSubtle = Color(0xFFF0F2F4),
    hairline = Color(0xFFE5E5E5),
    cardLip = Color(0xFFD4D4D4),
    textPrimary = Color(0xFF3C3C3C),
    textSecondary = Color(0xFF777777),
    textMuted = Color(0xFF9E9E9E),

    gateActive = Color(0xFF58CC02),
    gateActiveGloss = Color(0xFF89E219),
    gateActiveLip = Color(0xFF46A302),
    gateActiveContainer = Color(0xFFEBFBD9),

    gateCached = Color(0xFF1CB0F6),
    gateCachedGloss = Color(0xFF58CCFF),
    gateCachedLip = Color(0xFF1899D6),
    gateCachedContainer = Color(0xFFE3F5FE),

    gateBlocked = Color(0xFFFF9600),
    gateBlockedGloss = Color(0xFFFFB833),
    gateBlockedLip = Color(0xFFCC7800),
    gateBlockedContainer = Color(0xFFFFF2DF),

    beeGold = Color(0xFFFFC800),
    beeGoldGloss = Color(0xFFFFE066),
    beeGoldLip = Color(0xFFE5A400),
    beeGoldContainer = Color(0xFFFFF8DC),

    gateDanger = Color(0xFFFF4B4B),
    gateDangerGloss = Color(0xFFFF7878),
    gateDangerLip = Color(0xFFD33131),
    gateDangerContainer = Color(0xFFFFEAEA),

    beetlePurple = Color(0xFFCE82FF),
    beetlePurpleGloss = Color(0xFFE2B3FF),
    beetlePurpleLip = Color(0xFFA55EEA),
    beetlePurpleContainer = Color(0xFFF5EAFF),

    neutralFace = Color(0xFFF7F7F7),
    neutralLip = Color(0xFFD4D4D4)
)

object NullgateRadii {
    val HeroCard = 20.dp
    val SectionCard = 20.dp
    val PushButton = 16.dp
    val Banner = 16.dp
    val Chip = 12.dp

    val HeroShape = RoundedCornerShape(HeroCard)
    val CardShape = RoundedCornerShape(SectionCard)
    val ButtonShape = RoundedCornerShape(PushButton)
    val BannerShape = RoundedCornerShape(Banner)
    val ChipShape = RoundedCornerShape(Chip)
}

object NullgateTextStyles {
    val HeroMetric = TextStyle(
        fontFamily = NunitoFontFamily,
        fontWeight = FontWeight.Black,
        fontSize = 34.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.02).em,
        fontFeatureSettings = "tnum"
    )
    val HeroClock = TextStyle(
        fontFamily = NunitoFontFamily,
        fontWeight = FontWeight.Black,
        fontSize = 30.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.015).em,
        fontFeatureSettings = "tnum"
    )
    val MetricValue = TextStyle(
        fontFamily = NunitoFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.01).em,
        fontFeatureSettings = "tnum"
    )
    val ScreenTitle = TextStyle(
        fontFamily = NunitoFontFamily,
        fontWeight = FontWeight.Black,
        fontSize = 23.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.01).em
    )
    val SectionTitle = TextStyle(
        fontFamily = NunitoFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 15.5.sp,
        lineHeight = 20.sp
    )
    val Eyebrow = TextStyle(
        fontFamily = NunitoFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.8.sp
    )
    val DuoButton = TextStyle(
        fontFamily = NunitoFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 13.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.8.sp
    )
    val DuoButtonSmall = TextStyle(
        fontFamily = NunitoFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 11.5.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.7.sp
    )
    val Body = TextStyle(
        fontFamily = NunitoFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.5.sp,
        lineHeight = 19.sp
    )
    val BodyStrong = TextStyle(
        fontFamily = NunitoFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 14.5.sp,
        lineHeight = 19.sp
    )
    val Domain = TextStyle(
        fontFamily = NunitoFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum"
    )
    val Caption = TextStyle(
        fontFamily = NunitoFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
    val CaptionTnum = TextStyle(
        fontFamily = NunitoFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum"
    )
    val Pill = TextStyle(
        fontFamily = NunitoFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.3.sp,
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
            primary = tokens.gateActive,
            onPrimary = Color.White,
            secondary = tokens.gateCached,
            tertiary = tokens.gateBlocked,
            background = tokens.bgCanvas,
            onBackground = tokens.textPrimary,
            surface = tokens.surfaceBase,
            onSurface = tokens.textPrimary,
            surfaceVariant = tokens.surfaceElevated,
            onSurfaceVariant = tokens.textSecondary,
            outline = tokens.hairline,
            error = tokens.gateDanger
        )
    } else {
        lightColorScheme(
            primary = tokens.gateActive,
            onPrimary = Color.White,
            secondary = tokens.gateCached,
            tertiary = tokens.gateBlocked,
            background = tokens.bgCanvas,
            onBackground = tokens.textPrimary,
            surface = tokens.surfaceBase,
            onSurface = tokens.textPrimary,
            surfaceVariant = tokens.surfaceElevated,
            onSurfaceVariant = tokens.textSecondary,
            outline = tokens.hairline,
            error = tokens.gateDanger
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
