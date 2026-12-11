package org.example.project.theme

import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Core 5-Color Brand Palette
val Timberwolf = Color(0xFFDAD7CD)
val Sage = Color(0xFFA3B18A)
val FernGreen = Color(0xFF588157)
val HunterGreen = Color(0xFF3A5A40)
val PineForest = Color(0xFF344E41)

// Refined Surface & Text Tokens Derived from Brand Palette
val WarmPaper = Color(0xFFF4F3EE)
val CrispSurface = Color(0xFFFFFFFF)
val SoftCanvas = Color(0xFFECEAE3)
val MutedPine = Color(0xFF52665B)
val SageTint = Color(0xFFE6ECDF)

val AppLightColorScheme = lightColorScheme(
    primary = HunterGreen,
    onPrimary = Color.White,
    primaryContainer = SageTint,
    onPrimaryContainer = PineForest,
    secondary = FernGreen,
    onSecondary = Color.White,
    secondaryContainer = SoftCanvas,
    onSecondaryContainer = PineForest,
    tertiary = Sage,
    onTertiary = PineForest,
    background = WarmPaper,
    onBackground = PineForest,
    surface = CrispSurface,
    onSurface = PineForest,
    surfaceVariant = SoftCanvas,
    onSurfaceVariant = MutedPine,
    surfaceDim = Timberwolf,
    surfaceBright = CrispSurface,
    surfaceContainerLowest = CrispSurface,
    surfaceContainerLow = WarmPaper,
    surfaceContainer = SoftCanvas,
    surfaceContainerHigh = SoftCanvas,
    surfaceContainerHighest = Timberwolf,
    inverseSurface = PineForest,
    inverseOnSurface = CrispSurface,
    inversePrimary = SageTint,
    surfaceTint = HunterGreen,
    outline = Sage,
    outlineVariant = Timberwolf,
    error = Color(0xFFA6342E),
    onError = Color.White,
    errorContainer = Color(0xFFF9E2E0),
    onErrorContainer = Color(0xFF6B1D19),
)

@Immutable
data class AppStatusColors(
    val criticalContainer: Color = Color(0xFFF9E2E0),
    val criticalContent: Color = Color(0xFFA6342E),
    val lowContainer: Color = Color(0xFFF8EDD6),
    val lowContent: Color = Color(0xFF9A5B00),
    val healthyContainer: Color = SageTint,
    val healthyContent: Color = FernGreen,
    val mutedText: Color = MutedPine,
)

val DefaultAppStatusColors = AppStatusColors()

val LocalAppStatusColors = staticCompositionLocalOf { DefaultAppStatusColors }
