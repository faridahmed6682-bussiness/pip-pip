package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.example.data.ThemeMode

private val MunsiDarkColorScheme = darkColorScheme(
    primary = ElectricIndigo,
    onPrimary = ChromeBlueDark,
    primaryContainer = ChromeBlueContainer,
    onPrimaryContainer = Color(0xFFE3E8FF),
    secondary = AmethystGlow,
    onSecondary = Color(0xFF1C1038),
    secondaryContainer = TitaniumSurfaceHigh,
    onSecondaryContainer = DarkTextPrimary,
    tertiary = MintGreen,
    onTertiary = Color(0xFF023120),
    background = ObsidianDeep,
    onBackground = DarkTextPrimary,
    surface = TitaniumNavy,
    onSurface = DarkTextPrimary,
    surfaceVariant = TitaniumSurface,
    onSurfaceVariant = DarkTextSecondary,
    outline = TitaniumOrbit,
    outlineVariant = TitaniumOutline,
    error = ShieldRedSoft,
    onError = Color(0xFF3E0000),
    errorContainer = Color(0xFF421A22),
    onErrorContainer = Color(0xFFFFD8DE),
    surfaceContainerLowest = ObsidianDeep,
    surfaceContainerLow = TitaniumNavy,
    surfaceContainer = TitaniumSurface,
    surfaceContainerHigh = TitaniumSurfaceHigh,
    surfaceContainerHighest = Color(0xFF232A40)
)

private val MunsiIncognitoColorScheme = darkColorScheme(
    primary = IncognitoAccent,
    onPrimary = Color(0xFF231347),
    primaryContainer = Color(0xFF3A2966),
    onPrimaryContainer = Color(0xFFEDE9FE),
    secondary = AmethystGlow,
    onSecondary = IncognitoDeep,
    secondaryContainer = IncognitoSurfaceHigh,
    onSecondaryContainer = DarkTextPrimary,
    tertiary = MintGreen,
    onTertiary = Color(0xFF023120),
    background = IncognitoDeep,
    onBackground = DarkTextPrimary,
    surface = IncognitoSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = IncognitoSurfaceHigh,
    onSurfaceVariant = Color(0xFFC5BBD9),
    outline = Color(0xFF433861),
    outlineVariant = Color(0xFF2B2340),
    error = ShieldRedSoft,
    onError = Color(0xFF3E0000),
    surfaceContainerLowest = IncognitoDeep,
    surfaceContainerLow = IncognitoSurface,
    surfaceContainer = IncognitoSurfaceHigh,
    surfaceContainerHigh = Color(0xFF302648),
    surfaceContainerHighest = Color(0xFF3E315C)
)

private val MunsiLightColorScheme = lightColorScheme(
    primary = ChromeBlueLightAccent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0E6FF),
    onPrimaryContainer = Color(0xFF10205C),
    secondary = Color(0xFF6B4FE0),
    onSecondary = Color.White,
    secondaryContainer = LightSurfaceVariant,
    onSecondaryContainer = LightTextPrimary,
    tertiary = Color(0xFF0E9F6E),
    onTertiary = Color.White,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    outline = LightOutline,
    outlineVariant = Color(0xFFD9DFEE),
    error = ShieldRed,
    onError = Color.White,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF9FAFE),
    surfaceContainer = LightSurfaceVariant,
    surfaceContainerHigh = Color(0xFFE2E7F4),
    surfaceContainerHighest = Color(0xFFD5DCF0)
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
