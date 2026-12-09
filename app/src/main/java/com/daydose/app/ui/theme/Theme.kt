package com.daydose.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.daydose.app.R

val Manrope = FontFamily(
    Font(R.font.manrope_600, FontWeight.SemiBold),
    Font(R.font.manrope_700, FontWeight.Bold),
    Font(R.font.manrope_800, FontWeight.ExtraBold),
)
val Inter = FontFamily(
    Font(R.font.inter_400, FontWeight.Normal),
    Font(R.font.inter_500, FontWeight.Medium),
    Font(R.font.inter_600, FontWeight.SemiBold),
)

/** Colors beyond the Material scheme that the design system uses. */
@Immutable
data class DayColors(
    val background: Color,
    val card: Color,
    val ink: Color,
    val muted: Color,
    val line: Color,
    val accent: Color,
    val accentSoft: Color,
    val accentBright: Color,
    val hero: Color,
    val heroTrack: Color,
    val heroMuted: Color,
    val warnBg: Color,
    val warnInk: Color,
    val danger: Color,
    val diastolic: Color,
)

private val LightDay = DayColors(
    background = Color(0xFFF3F5F7),
    card = Color(0xFFFFFFFF),
    ink = Color(0xFF0F1B2D),
    muted = Color(0xFF556170),
    line = Color(0xFFE3E8EE),
    accent = Color(0xFF0E6F68),
    accentSoft = Color(0xFFDCEFEC),
    accentBright = Color(0xFF5EE0C9),
    hero = Color(0xFF0F1B2D),
    heroTrack = Color(0xFF2A3A52),
    heroMuted = Color(0xFFB9C4D3),
    warnBg = Color(0xFFFFF4E5),
    warnInk = Color(0xFF7A3A05),
    danger = Color(0xFFC2410C),
    diastolic = Color(0xFFE8833A),
)

private val DarkDay = DayColors(
    background = Color(0xFF0B1626),
    card = Color(0xFF132338),
    ink = Color(0xFFF1F4F8),
    muted = Color(0xFFA3B0C2),
    line = Color(0xFF22344D),
    accent = Color(0xFF2BB3A3),
    accentSoft = Color(0xFF12383A),
    accentBright = Color(0xFF5EE0C9),
    hero = Color(0xFF17304C),
    heroTrack = Color(0xFF2A4566),
    heroMuted = Color(0xFFB9C4D3),
    warnBg = Color(0xFF3A2610),
    warnInk = Color(0xFFFFCB8A),
    danger = Color(0xFFFF8A5B),
    diastolic = Color(0xFFF2A065),
)

val LocalDayColors = staticCompositionLocalOf { LightDay }

/** True when the person turned on Easy mode: bigger text and fewer things on screen. */
val LocalEasyMode = staticCompositionLocalOf { false }

object Day {
    val colors: DayColors
        @Composable get() = LocalDayColors.current
    val easy: Boolean
        @Composable get() = LocalEasyMode.current
}

private val BaseTypography = Typography(
    displaySmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 40.sp, letterSpacing = (-1).sp),
    headlineMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp),
    titleLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 18.sp),
    titleMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 16.sp),
    titleSmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 15.sp),
    bodyLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 16.sp),
    bodyMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 14.sp),
    bodySmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 13.sp),
    labelLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
    labelMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
    labelSmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
)

private fun TextStyle.bigger(f: Float) =
    copy(fontSize = if (fontSize.isSpecified) fontSize * f else fontSize, lineHeight = if (lineHeight.isSpecified) lineHeight * f else lineHeight)

private fun Typography.map(f: (TextStyle) -> TextStyle) = Typography(
    displayLarge = f(displayLarge), displayMedium = f(displayMedium), displaySmall = f(displaySmall),
    headlineLarge = f(headlineLarge), headlineMedium = f(headlineMedium), headlineSmall = f(headlineSmall),
    titleLarge = f(titleLarge), titleMedium = f(titleMedium), titleSmall = f(titleSmall),
    bodyLarge = f(bodyLarge), bodyMedium = f(bodyMedium), bodySmall = f(bodySmall),
    labelLarge = f(labelLarge), labelMedium = f(labelMedium), labelSmall = f(labelSmall),
)

// Long medicine names that don't fit on one line break with a hyphen instead of mid-word.
private val AppTypography = BaseTypography.map { it.copy(hyphens = Hyphens.Auto) }
private val EasyTypography = AppTypography.map { it.bigger(1.2f) }

private val AppShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun DaydoseTheme(darkTheme: Boolean = isSystemInDarkTheme(), easyMode: Boolean = false, content: @Composable () -> Unit) {
    val day = if (darkTheme) DarkDay else LightDay
    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = day.accent, onPrimary = Color.White,
            primaryContainer = day.accentSoft, onPrimaryContainer = day.ink,
            background = day.background, onBackground = day.ink,
            surface = day.card, onSurface = day.ink,
            surfaceVariant = day.card, onSurfaceVariant = day.muted,
            surfaceContainer = day.card, surfaceContainerHigh = day.card, surfaceContainerLow = day.background,
            outline = day.line, error = day.danger,
        )
    } else {
        lightColorScheme(
            primary = day.accent, onPrimary = Color.White,
            primaryContainer = day.accentSoft, onPrimaryContainer = day.ink,
            background = day.background, onBackground = day.ink,
            surface = day.card, onSurface = day.ink,
            surfaceVariant = day.background, onSurfaceVariant = day.muted,
            surfaceContainer = day.card, surfaceContainerHigh = day.card, surfaceContainerLow = day.background,
            outline = day.line, error = day.danger,
        )
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
            WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !darkTheme
        }
    }
    // Easy mode makes the app's text styles 20% bigger. The phone's own font size still applies
    // on top through Android's font scaling, which grows large text less than small text, so big
    // phone font sizes no longer push words out of their boxes.
    CompositionLocalProvider(LocalDayColors provides day, LocalEasyMode provides easyMode) {
        MaterialTheme(colorScheme = scheme, typography = if (easyMode) EasyTypography else AppTypography, shapes = AppShapes, content = content)
    }
}

