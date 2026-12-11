package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape

private val CamSatDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = OnElectricCyan,
    primaryContainer = ElectricCyanContainer,
    onPrimaryContainer = ElectricCyan,
    secondary = SkySignal,
    onSecondary = Color(0xFF001E2E),
    secondaryContainer = Color(0xFF0C2D48),
    onSecondaryContainer = Color(0xFFBAE6FD),
    tertiary = EmeraldLock,
    onTertiary = Color(0xFF002114),
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = Color(0xFFA7F3D0),
    background = DeepNavyBg,
    onBackground = TextPrimary,
    surface = BlueprintSurface,
    onSurface = TextPrimary,
    surfaceVariant = BlueprintSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = BlueprintCardBorder,
    outlineVariant = Color(0xFF1E293B),
    error = CrimsonAlert,
    onError = Color.White,
    errorContainer = CrimsonContainer,
    onErrorContainer = Color(0xFFFCA5A5)
)

val CamSatShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp)
)

@Composable
fun CamSatTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = CamSatDarkColorScheme,
        typography = Typography,
        shapes = CamSatShapes,
        content = content
    )
}
