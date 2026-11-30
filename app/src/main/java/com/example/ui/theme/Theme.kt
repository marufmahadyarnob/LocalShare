package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val LocalShareColorScheme = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = MidnightBackground,
    primaryContainer = MidnightElevatedSurface,
    onPrimaryContainer = ElectricBlueGlow,
    secondary = ElectricBlueDim,
    onSecondary = PrimaryText,
    secondaryContainer = MidnightElevatedSurface,
    onSecondaryContainer = PrimaryText,
    tertiary = SuccessGreen,
    onTertiary = MidnightBackground,
    background = MidnightBackground,
    onBackground = PrimaryText,
    surface = MidnightSurface,
    onSurface = PrimaryText,
    surfaceVariant = MidnightElevatedSurface,
    onSurfaceVariant = SecondaryText,
    surfaceContainerLowest = MidnightBackground,
    surfaceContainerLow = MidnightSurface,
    surfaceContainer = MidnightSurface,
    surfaceContainerHigh = MidnightElevatedSurface,
    surfaceContainerHighest = MidnightElevatedSurface,
    outline = BorderSlate,
    outlineVariant = BorderSlate,
    error = ErrorRed,
    onError = MidnightBackground,
)

private val LocalShareShapes = Shapes(
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun LocalShareTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = LocalShareColorScheme,
        typography = Typography,
        shapes = LocalShareShapes,
        content = content,
    )
}
