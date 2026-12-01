package com.duewise.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape

enum class ThemePreference(val wireValue: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromWire(value: String): ThemePreference = entries.firstOrNull { it.wireValue == value } ?: SYSTEM
    }
}

@Immutable
data class DuewiseColors(
    val background: Color,
    val surface: Color,
    val panel: Color,
    val ink: Color,
    val muted: Color,
    val line: Color,
    val brand: Color,
    val brandStrong: Color,
    val brandSoft: Color,
    val flame: Color,
    val onyx: Color,
    val success: Color,
    val successSoft: Color,
    val warning: Color,
    val warningSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val onAccent: Color = Color.White,
    val dark: Boolean,
) {
    val brandGradient: Brush get() = Brush.linearGradient(listOf(flame, brand))
    val heroGradient: Brush get() = Brush.linearGradient(
        listOf(onyx, if (dark) Color(0xFF3B2714) else Color(0xFF513015)),
    )
}

private val LightColors = DuewiseColors(
    background = Color(250, 248, 244),
    surface = Color.White,
    panel = Color(245, 241, 234),
    ink = Color(28, 23, 18),
    muted = Color(122, 110, 96),
    line = Color(233, 226, 215),
    brand = Color(234, 140, 20),
    brandStrong = Color(200, 106, 12),
    brandSoft = Color(253, 240, 214),
    flame = Color(249, 115, 22),
    onyx = Color(24, 20, 16),
    success = Color(21, 128, 61),
    successSoft = Color(231, 247, 235),
    warning = Color(161, 98, 7),
    warningSoft = Color(254, 243, 199),
    danger = Color(185, 28, 28),
    dangerSoft = Color(254, 235, 235),
    dark = false,
)

private val DarkColors = DuewiseColors(
    background = Color(16, 14, 12),
    surface = Color(26, 23, 20),
    panel = Color(34, 30, 26),
    ink = Color(245, 240, 233),
    muted = Color(165, 154, 141),
    line = Color(48, 43, 37),
    brand = Color(245, 165, 45),
    brandStrong = Color(234, 140, 20),
    brandSoft = Color(58, 43, 20),
    flame = Color(251, 146, 60),
    onyx = Color(20, 17, 14),
    success = Color(134, 239, 172),
    successSoft = Color(20, 56, 32),
    warning = Color(253, 211, 106),
    warningSoft = Color(67, 47, 15),
    danger = Color(252, 165, 165),
    dangerSoft = Color(69, 27, 27),
    onAccent = Color(28, 20, 10),
    dark = true,
)

private val LocalDuewiseColors = staticCompositionLocalOf { LightColors }

object DuewiseTheme {
    val colors: DuewiseColors
        @Composable get() = LocalDuewiseColors.current
    val displayFont: FontFamily get() = FontFamily.SansSerif
}

private val DuewiseShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private val DuewiseTypography = Typography(
    displayLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.ExtraBold, fontSize = 46.sp, lineHeight = 50.sp, letterSpacing = (-1.6).sp),
    displaySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.ExtraBold, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-1.0).sp),
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.8).sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 25.sp, lineHeight = 31.sp, letterSpacing = (-0.6).sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 10.sp, lineHeight = 14.sp, letterSpacing = 1.sp),
)

fun shouldUseDarkTheme(preference: ThemePreference, systemDark: Boolean): Boolean = when (preference) {
    ThemePreference.DARK -> true
    ThemePreference.LIGHT -> false
    ThemePreference.SYSTEM -> systemDark
}

@Composable
fun DuewiseTheme(
    preference: ThemePreference = ThemePreference.SYSTEM,
    content: @Composable () -> Unit,
) {
    val dark = shouldUseDarkTheme(preference, isSystemInDarkTheme())
    val colors = if (dark) DarkColors else LightColors
    val materialColors = if (dark) darkColorScheme(
        primary = colors.brand,
        onPrimary = colors.onAccent,
        primaryContainer = colors.brandSoft,
        onPrimaryContainer = colors.brand,
        secondary = colors.flame,
        onSecondary = colors.onAccent,
        background = colors.background,
        onBackground = colors.ink,
        surface = colors.surface,
        onSurface = colors.ink,
        surfaceVariant = colors.panel,
        onSurfaceVariant = colors.muted,
        surfaceContainer = colors.surface,
        surfaceContainerHigh = colors.panel,
        outline = colors.line,
        outlineVariant = colors.line,
        error = colors.danger,
        onError = Color.White,
        errorContainer = colors.dangerSoft,
        onErrorContainer = colors.danger,
    ) else lightColorScheme(
        primary = colors.brandStrong,
        onPrimary = colors.onAccent,
        primaryContainer = colors.brandSoft,
        onPrimaryContainer = colors.brandStrong,
        secondary = colors.flame,
        onSecondary = colors.onAccent,
        background = colors.background,
        onBackground = colors.ink,
        surface = colors.surface,
        onSurface = colors.ink,
        surfaceVariant = colors.panel,
        onSurfaceVariant = colors.muted,
        surfaceContainer = colors.surface,
        surfaceContainerHigh = colors.panel,
        outline = colors.line,
        outlineVariant = colors.line,
        error = colors.danger,
        onError = Color.White,
        errorContainer = colors.dangerSoft,
        onErrorContainer = colors.danger,
    )
    CompositionLocalProvider(LocalDuewiseColors provides colors) {
        MaterialTheme(
            colorScheme = materialColors,
            typography = DuewiseTypography,
            shapes = DuewiseShapes,
            content = content,
        )
    }
}
