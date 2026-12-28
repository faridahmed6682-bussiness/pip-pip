package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.example.data.ThemeMode

private val MunsiDarkColorScheme = darkColorScheme(
    primary = ChromeBlue,
    onPrimary = ChromeBlueDark,
    primaryContainer = ChromeBlueContainer,
    onPrimaryContainer = Color(0xFFD3E3FD),
    secondary = TitaniumPeriwinkle,
    onSecondary = TitaniumNavy,
    secondaryContainer = TitaniumSurfaceHigh,
    onSecondaryContainer = DarkTextPrimary,
    tertiary = SafeGreen,
    onTertiary = Color(0xFF003919),
    background = ObsidianDeep,
    onBackground = DarkTextPrimary,
    surface = TitaniumNavy,
    onSurface = DarkTextPrimary,
    surfaceVariant = TitaniumSurface,
    onSurfaceVariant = DarkTextSecondary,
    outline = TitaniumOutline,
    outlineVariant = Color(0xFF2D2D48),
    error = ShieldRedSoft,
    onError = Color(0xFF3E0000),
    errorContainer = Color(0xFF5A1616),
    onErrorContainer = Color(0xFFFFDAD6),
    surfaceContainerLowest = ObsidianDeep,
    surfaceContainerLow = TitaniumNavy,
    surfaceContainer = TitaniumSurface,
    surfaceContainerHigh = TitaniumSurfaceHigh,
    surfaceContainerHighest = Color(0xFF353558)
)

private val MunsiIncognitoColorScheme = darkColorScheme(
    primary = IncognitoAccent,
    onPrimary = Color(0xFF231347),
    primaryContainer = Color(0xFF3F2E6B),
    onPrimaryContainer = Color(0xFFEDE9FE),
    secondary = TitaniumPeriwinkle,
    onSecondary = IncognitoDeep,
    secondaryContainer = IncognitoSurfaceHigh,
    onSecondaryContainer = DarkTextPrimary,
    tertiary = SafeGreen,
    onTertiary = Color(0xFF003919),
    background = IncognitoDeep,
    onBackground = DarkTextPrimary,
    surface = IncognitoSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = IncognitoSurfaceHigh,
    onSurfaceVariant = Color(0xFFC5BBD9),
    outline = Color(0xFF4A3F68),
    outlineVariant = Color(0xFF342B4C),
    error = ShieldRedSoft,
    onError = Color(0xFF3E0000),
    surfaceContainerLowest = IncognitoDeep,
    surfaceContainerLow = IncognitoSurface,
    surfaceContainer = IncognitoSurfaceHigh,
    surfaceContainerHigh = Color(0xFF3C3258),
    surfaceContainerHighest = Color(0xFF483C68)
)

private val MunsiLightColorScheme = lightColorScheme(
    primary = ChromeBlueLightAccent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE7FF),
    onPrimaryContainer = Color(0xFF0A2463),
    secondary = Color(0xFF56568A),
    onSecondary = Color.White,
    secondaryContainer = LightSurfaceVariant,
    onSecondaryContainer = LightTextPrimary,
    tertiary = Color(0xFF146C2E),
    onTertiary = Color.White,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    outline = LightOutline,
    outlineVariant = Color(0xFFDDE0EC),
    error = ShieldRed,
    onError = Color.White,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF9FAFD),
    surfaceContainer = LightSurfaceVariant,
    surfaceContainerHigh = Color(0xFFE0E3F0),
    surfaceContainerHighest = Color(0xFFD6DAE9)
)

@Composable
fun MunsiBrowserTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    isIncognito: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        isIncognito -> MunsiIncognitoColorScheme
        themeMode == ThemeMode.DARK -> MunsiDarkColorScheme
        themeMode == ThemeMode.LIGHT -> MunsiLightColorScheme
        isSystemInDarkTheme() -> MunsiDarkColorScheme
        else -> MunsiLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
