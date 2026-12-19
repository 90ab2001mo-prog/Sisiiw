package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

private val ClanPilotColorScheme = darkColorScheme(
    primary = ClashGold,
    onPrimary = ObsidianBg,
    primaryContainer = ClashGoldDim,
    onPrimaryContainer = ClashGold,
    secondary = ElixirViolet,
    onSecondary = ObsidianBg,
    secondaryContainer = ElixirVioletDim,
    onSecondaryContainer = ElixirViolet,
    tertiary = EmeraldLive,
    onTertiary = ObsidianBg,
    error = CrimsonStop,
    onError = TextPrimary,
    errorContainer = CrimsonDim,
    onErrorContainer = CrimsonStop,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = CharcoalSurface,
    onSurface = TextPrimary,
    surfaceVariant = ElevatedSlate,
    onSurfaceVariant = TextSecondary,
    outline = OutlineSlate,
)

private val ClanPilotShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
)

@Composable
fun ClanPilotTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ClanPilotColorScheme,
        typography = Typography,
        shapes = ClanPilotShapes,
        content = content,
    )
}
