package org.example.project.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Brand palette — restrained olive, reserved for one primary CTA per view.
val HunterGreen = Color(0xFF3A5A40)
val PineForest = Color(0xFF344E41)
val FernGreen = Color(0xFF588157)
val Sage = Color(0xFFA3B18A)
val Timberwolf = Color(0xFFDAD7CD)
val OliveLuminous = Color(0xFF739E72)
val SageLuminous = Color(0xFF9BC497)
val OliveInk = Color(0xFF111812)
val HealthyInk = Color(0xFF070707)

// Light Mode surface ladder — warm stone paper, never glaring pure white canvas.
val LightCanvas = Color(0xFFF4F3EE)
val LightCard = Color(0xFFFCFCFA)
val LightCardPure = Color(0xFFEFECE2)
val LightTile = Color(0xFFECEAE3)
val LightInput = Color(0xFFF7F6F2)
val LightOutline = Color(0xFFDAD7CD)
val LightOutlineStrong = Color(0xFFB8B4A8)

// Dark Mode surface ladder — elevated charcoal-olive with clear luminance steps.
val DarkCanvas = Color(0xFF161B17)
val DarkCard = Color(0xFF202722)
val DarkCardPure = Color(0xFF242C26)
val DarkTile = Color(0xFF2A332C)
val DarkInput = Color(0xFF2A332C)
val DarkOutline = Color(0xFF364239)
val DarkOutlineStrong = Color(0xFF435246)

val AppLightColorScheme = lightColorScheme(
    primary = HunterGreen,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6ECDF),
    onPrimaryContainer = PineForest,
    secondary = FernGreen,
    onSecondary = HealthyInk,
    secondaryContainer = LightCardPure,
    onSecondaryContainer = PineForest,
    tertiary = Sage,
    onTertiary = PineForest,
    background = LightCanvas,
    onBackground = PineForest,
    surface = LightCard,
    onSurface = PineForest,
    surfaceVariant = LightTile,
    onSurfaceVariant = Color(0xFF52665B),
    surfaceDim = LightTile,
    surfaceBright = LightCard,
    surfaceContainerLowest = LightInput,
    surfaceContainerLow = LightCard,
    surfaceContainer = LightCardPure,
    surfaceContainerHigh = LightTile,
    surfaceContainerHighest = LightOutline,
    inverseSurface = PineForest,
    inverseOnSurface = LightCard,
    inversePrimary = Color(0xFFE6ECDF),
    surfaceTint = HunterGreen,
    outline = LightOutlineStrong,
    outlineVariant = LightOutline,
    error = Color(0xFF8C4314),
    onError = Color.White,
    errorContainer = Color(0xFFF6E9DC),
    onErrorContainer = Color(0xFF8C4314),
)

val AppDarkColorScheme = darkColorScheme(
    primary = OliveLuminous,
    onPrimary = OliveInk,
    primaryContainer = Color(0xFF223426),
    onPrimaryContainer = SageLuminous,
    secondary = SageLuminous,
    onSecondary = OliveInk,
    secondaryContainer = DarkCardPure,
    onSecondaryContainer = Color(0xFFECEEE9),
    tertiary = SageLuminous,
    onTertiary = OliveInk,
    background = DarkCanvas,
    onBackground = Color(0xFFECEEE9),
    surface = DarkCard,
    onSurface = Color(0xFFECEEE9),
    surfaceVariant = DarkTile,
    onSurfaceVariant = Color(0xFFA8B5AA),
    surfaceDim = DarkCanvas,
    surfaceBright = DarkCardPure,
    surfaceContainerLowest = DarkCanvas,
    surfaceContainerLow = DarkCard,
    surfaceContainer = DarkCard,
    surfaceContainerHigh = DarkCardPure,
    surfaceContainerHighest = DarkTile,
    inverseSurface = Color(0xFFECEEE9),
    inverseOnSurface = DarkCanvas,
    inversePrimary = HunterGreen,
    surfaceTint = OliveLuminous,
    outline = DarkOutlineStrong,
    outlineVariant = DarkOutline,
    error = Color(0xFFF28B82),
    onError = Color(0xFF3D2220),
    errorContainer = Color(0xFF3D2220),
    onErrorContainer = Color(0xFFF28B82),
)

@Immutable
data class AppSurfaceColors(
    val canvas: Color = LightCanvas,
    val card: Color = LightCard,
    val cardPure: Color = LightCardPure,
    val tile: Color = LightTile,
    val input: Color = LightInput,
    val outline: Color = LightOutline,
    val outlineStrong: Color = LightOutlineStrong,
)

val AppLightSurfaceColors = AppSurfaceColors()

val AppDarkSurfaceColors = AppSurfaceColors(
    canvas = DarkCanvas,
    card = DarkCard,
    cardPure = DarkCardPure,
    tile = DarkTile,
    input = DarkInput,
    outline = DarkOutline,
    outlineStrong = DarkOutlineStrong,
)

val DefaultAppSurfaceColors = AppLightSurfaceColors

val LocalAppSurfaceColors = staticCompositionLocalOf { DefaultAppSurfaceColors }

@Immutable
data class AppStatusColors(
    val criticalContainer: Color = Color(0xFFF6E9DC),
    val criticalContent: Color = Color(0xFF8C4314),
    val lowContainer: Color = Color(0xFFEFE9DF),
    val lowContent: Color = Color(0xFF6D542E),
    val healthyContainer: Color = Color(0xFFE6ECDF),
    val healthyContent: Color = PineForest,
    val mutedText: Color = Color(0xFF52665B),
    val criticalBorder: Color? = null,
    val lowBorder: Color? = null,
    val healthyBorder: Color? = null,
)

val AppLightStatusColors = AppStatusColors()

val AppDarkStatusColors = AppStatusColors(
    criticalContainer = Color(0xFF3D2220),
    criticalContent = Color(0xFFF28B82),
    lowContainer = Color(0xFF2F2921),
    lowContent = Color(0xFFD6B88D),
    healthyContainer = Color(0xFF223426),
    healthyContent = SageLuminous,
    mutedText = Color(0xFFA8B5AA),
    criticalBorder = Color(0xFF6B3430),
    lowBorder = Color(0xFF574B3A),
    healthyBorder = Color(0xFF3D5B42),
)

val DefaultAppStatusColors = AppLightStatusColors

val LocalAppStatusColors = staticCompositionLocalOf { DefaultAppStatusColors }
