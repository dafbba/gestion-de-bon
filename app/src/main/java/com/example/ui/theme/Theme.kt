package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val BetonDarkColorScheme = darkColorScheme(
    primary = SteelBlueLight,
    onPrimary = NavyDeep,
    primaryContainer = SteelBlueContainer,
    onPrimaryContainer = DarkTextPrimary,
    secondary = AmberLight,
    onSecondary = NavyDeep,
    secondaryContainer = AmberContainerDark,
    onSecondaryContainer = AmberLight,
    tertiary = EmeraldOk,
    onTertiary = NavyDeep,
    tertiaryContainer = EmeraldContainerDark,
    onTertiaryContainer = EmeraldOk,
    error = CoralAlert,
    onError = Color.White,
    errorContainer = CoralContainerDark,
    onErrorContainer = Color(0xFFFCA5A5),
    background = NavyDeep,
    onBackground = DarkTextPrimary,
    surface = NavySurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = NavyCard,
    onSurfaceVariant = DarkTextSecondary,
    outline = NavyBorder,
    outlineVariant = Color(0xFF1F3452),
)

private val BetonLightColorScheme = lightColorScheme(
    primary = SteelBlue,
    onPrimary = Color.White,
    primaryContainer = SteelBlueSoftBg,
    onPrimaryContainer = Color(0xFF102A63),
    secondary = AmberAccent,
    onSecondary = NavyDeep,
    secondaryContainer = AmberContainerLight,
    onSecondaryContainer = Color(0xFF6B3C04),
    tertiary = EmeraldOk,
    onTertiary = Color.White,
    tertiaryContainer = EmeraldContainerLight,
    onTertiaryContainer = Color(0xFF064E3B),
    error = CoralAlert,
    onError = Color.White,
    errorContainer = CoralContainerLight,
    onErrorContainer = Color(0xFF7F1D1D),
    background = LightCanvas,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    outline = LightBorder,
    outlineVariant = Color(0xFFE3EAF5),
)

val BetonShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun GestionBetonTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) BetonDarkColorScheme else BetonLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = BetonShapes,
        content = content,
    )
}
