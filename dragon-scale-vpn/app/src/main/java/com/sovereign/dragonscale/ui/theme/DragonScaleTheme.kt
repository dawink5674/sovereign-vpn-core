package com.sovereign.dragonscale.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val SovereignKeepColorScheme = darkColorScheme(
    primary = KeepGold,
    onPrimary = SurfaceDeep,
    primaryContainer = KeepGoldDim,
    onPrimaryContainer = TextPrimary,

    secondary = KeepCrimson,
    onSecondary = TextPrimary,
    secondaryContainer = KeepCrimsonDim,
    onSecondaryContainer = TextPrimary,

    tertiary = KeepMoss,
    onTertiary = TextPrimary,

    background = SurfaceDeep,
    onBackground = TextPrimary,

    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceCard,
    onSurfaceVariant = TextSecondary,

    error = StatusDisconnected,
    onError = TextPrimary,

    outline = TextMuted,
)

@Composable
fun DragonScaleTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SovereignKeepColorScheme,
        typography = DragonScaleTypography,
        content = content
    )
}
