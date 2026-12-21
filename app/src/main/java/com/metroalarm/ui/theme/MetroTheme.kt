package com.metroalarm.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils

enum class ThemePreference {
    SYSTEM,
    LIGHT,
    DARK
}

@Immutable
data class MetroExtendedColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val mapBackground: Color,
    val mapWater: Color,
    val mapPanelSurface: Color,
    val mapCardSurface: Color,
    val mapPillSurface: Color,
    val mapLabelText: Color,
    val mapLabelDimmed: Color,
    val mapLabelHalo: Color,
    val mapStationStroke: Color,
    val mapClosedStation: Color,
    val mapOriginPin: Color,
    val mapDestinationPin: Color,
    val mapTransferBridge: Color,
    val alarmBackground: Color,
    val alarmAccent: Color,
    val alarmButtonContainer: Color,
    val alarmButtonContent: Color,
    val alarmSecondaryBorder: Color
)

private val DarkExtendedColors = MetroExtendedColors(
    success = Color(0xFF4ADE80),
    onSuccess = Color(0xFF00391A),
    successContainer = Color(0xFF104024),
    onSuccessContainer = Color(0xFFBDF7D0),
    warning = Color(0xFFFFB74D),
    onWarning = Color(0xFF3E2200),
    warningContainer = Color(0xFF4A2E06),
    onWarningContainer = Color(0xFFFFE0B2),
    mapBackground = Color(0xFF1A1D23),
    mapWater = Color(0xFF28343F),
    mapPanelSurface = Color(0xFF13161B),
    mapCardSurface = Color(0xFF20242C),
    mapPillSurface = Color(0xFF232832),
    mapLabelText = Color(0xFFE6EAF0),
    mapLabelDimmed = Color(0xFF8C96A6),
    mapLabelHalo = Color(0xCC13161B),
    mapStationStroke = Color(0xFF1A1D23),
    mapClosedStation = Color(0xFFE57373),
    mapOriginPin = Color(0xFFE53935),
    mapDestinationPin = Color(0xFF1E88E5),
    mapTransferBridge = Color(0xFFF0F4FA),
    alarmBackground = Color(0xFF14090D),
    alarmAccent = Color(0xFFFF8A80),
    alarmButtonContainer = Color(0xFF1B7A43),
    alarmButtonContent = Color.White,
    alarmSecondaryBorder = Color.White.copy(alpha = 0.65f)
)

private val LightExtendedColors = MetroExtendedColors(
    success = Color(0xFF1B7A43),
    onSuccess = Color.White,
    successContainer = Color(0xFFD7F3E2),
    onSuccessContainer = Color(0xFF08381C),
    warning = Color(0xFFC77700),
    onWarning = Color.White,
    warningContainer = Color(0xFFFFF0D1),
    onWarningContainer = Color(0xFF4A2A00),
    mapBackground = Color(0xFFF1F4F9),
    mapWater = Color(0xFFCFE2F3),
    mapPanelSurface = Color(0xFFFFFFFF),
    mapCardSurface = Color(0xFFF6F8FC),
    mapPillSurface = Color(0xFFEAF0F8),
    mapLabelText = Color(0xFF1C222B),
    mapLabelDimmed = Color(0xFF6B7686),
    mapLabelHalo = Color(0xCCF1F4F9),
    mapStationStroke = Color(0xFFF1F4F9),
    mapClosedStation = Color(0xFFC62828),
    mapOriginPin = Color(0xFFD32F2F),
    mapDestinationPin = Color(0xFF005EB8),
    mapTransferBridge = Color(0xFFFFFFFF),
    alarmBackground = Color(0xFF14090D),
    alarmAccent = Color(0xFFFF8A80),
    alarmButtonContainer = Color(0xFF1B7A43),
    alarmButtonContent = Color.White,
    alarmSecondaryBorder = Color.White.copy(alpha = 0.65f)
)

val LocalMetroExtendedColors = staticCompositionLocalOf { DarkExtendedColors }

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF4DA3FF),
    onPrimary = Color(0xFF002447),
    primaryContainer = Color(0xFF0E3A66),
    onPrimaryContainer = Color(0xFFD6E9FF),
    secondary = Color(0xFF63D49B),
    onSecondary = Color(0xFF003820),
    secondaryContainer = Color(0xFF14422E),
    onSecondaryContainer = Color(0xFFC4F5DC),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF4A0005),
    errorContainer = Color(0xFF5A1D22),
    onErrorContainer = Color(0xFFFFDAD8),
    background = Color(0xFF0F131A),
    onBackground = Color(0xFFE8EDF5),
    surface = Color(0xFF171D26),
    onSurface = Color(0xFFE8EDF5),
    surfaceVariant = Color(0xFF212936),
    onSurfaceVariant = Color(0xFFAAB4C4)
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF005EB8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E7FF),
    onPrimaryContainer = Color(0xFF001D3A),
    secondary = Color(0xFF008748),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD3F2E2),
    onSecondaryContainer = Color(0xFF002914),
    error = Color(0xFFD32F2F),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF6F8FC),
    onBackground = Color(0xFF181E27),
    surface = Color.White,
    onSurface = Color(0xFF181E27),
    surfaceVariant = Color(0xFFE9EEF6),
    onSurfaceVariant = Color(0xFF4E5B6E)
)

val MetroShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

val MetroTypography = Typography(
    displaySmall = TextStyle(
        fontSize = 34.sp,
        lineHeight = 40.sp,
        fontWeight = FontWeight.ExtraBold,
        fontFeatureSettings = "tnum"
    ),
    headlineSmall = TextStyle(
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.Bold
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Bold
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyLarge = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum"
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum"
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum"
    )
)

object MetroTheme {
    val extended: MetroExtendedColors
        @Composable get() = LocalMetroExtendedColors.current
}

@Composable
fun isThemeDark(themePreference: ThemePreference): Boolean = when (themePreference) {
    ThemePreference.SYSTEM -> isSystemInDarkTheme()
    ThemePreference.LIGHT -> false
    ThemePreference.DARK -> true
}

@Composable
fun MetroAlarmTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkScheme else LightScheme
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors
    CompositionLocalProvider(LocalMetroExtendedColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MetroTypography,
            shapes = MetroShapes,
            content = content
        )
    }
}

fun parseLineColor(hex: String): Color {
    return runCatching {
        Color(android.graphics.Color.parseColor(hex))
    }.getOrDefault(Color(0xFF4DA3FF))
}

fun contrastContentColorFor(background: Color): Color {
    val argb = android.graphics.Color.argb(
        (background.alpha * 255).toInt().coerceIn(0, 255),
        (background.red * 255).toInt().coerceIn(0, 255),
        (background.green * 255).toInt().coerceIn(0, 255),
        (background.blue * 255).toInt().coerceIn(0, 255)
    )
    return if (ColorUtils.calculateLuminance(argb) > 0.45) Color(0xFF141820) else Color.White
}
