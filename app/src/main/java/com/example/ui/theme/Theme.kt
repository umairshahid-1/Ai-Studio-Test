package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

val HushStudioDarkColorScheme = darkColorScheme(
    primary = StudioMintPrimary,
    onPrimary = StudioOnPrimary,
    primaryContainer = StudioPrimaryContainer,
    onPrimaryContainer = StudioOnPrimaryContainer,
    secondary = StudioCoralSecondary,
    onSecondary = StudioOnSecondary,
    secondaryContainer = StudioSecondaryContainer,
    onSecondaryContainer = StudioOnSecondaryContainer,
    tertiary = StudioAmberTertiary,
    onTertiary = StudioOnTertiary,
    tertiaryContainer = StudioTertiaryContainer,
    onTertiaryContainer = StudioOnTertiaryContainer,
    error = StudioError,
    onError = StudioOnError,
    errorContainer = StudioErrorContainer,
    onErrorContainer = StudioOnErrorContainer,
    background = StudioSurface,
    onBackground = StudioOnSurface,
    surface = StudioSurface,
    onSurface = StudioOnSurface,
    surfaceVariant = StudioSurfaceContainerHigh,
    onSurfaceVariant = StudioOnSurfaceVariant,
    surfaceDim = StudioSurfaceDim,
    surfaceBright = StudioSurfaceBright,
    surfaceContainerLowest = StudioSurfaceContainerLowest,
    surfaceContainerLow = StudioSurfaceContainerLow,
    surfaceContainer = StudioSurfaceContainer,
    surfaceContainerHigh = StudioSurfaceContainerHigh,
    surfaceContainerHighest = StudioSurfaceContainerHighest,
    outline = StudioOutline,
    outlineVariant = StudioOutlineVariant,
    inverseSurface = StudioInverseSurface,
    inverseOnSurface = StudioInverseOnSurface,
    inversePrimary = StudioInversePrimary,
)

val HushStudioShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun HushStudioTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = HushStudioDarkColorScheme,
        typography = HushStudioTypography,
        shapes = HushStudioShapes,
        content = content,
    )
}
