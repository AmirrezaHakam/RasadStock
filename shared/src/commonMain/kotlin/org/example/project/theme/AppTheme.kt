package org.example.project.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import org.example.project.generated.resources.Res
import org.example.project.generated.resources.vazirmatn_bold
import org.example.project.generated.resources.vazirmatn_medium
import org.example.project.generated.resources.vazirmatn_regular
import org.jetbrains.compose.resources.Font

@Composable
fun vazirmatnFamily(): FontFamily = FontFamily(
    Font(Res.font.vazirmatn_regular, FontWeight.Normal),
    Font(Res.font.vazirmatn_medium, FontWeight.Medium),
    Font(Res.font.vazirmatn_bold, FontWeight.Bold),
)

/** Runtime light/dark mode state, owned by the root [org.example.project.App] composable. */
val LocalIsDarkTheme = staticCompositionLocalOf { false }

/** Event hook exposed by the root [org.example.project.App] so any bar can request a theme flip. */
val LocalToggleDarkTheme = staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
fun AppTheme(
    darkTheme: Boolean = false,
    onToggleDarkTheme: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val vazirmatn = vazirmatnFamily()

    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Rtl,
        LocalAppStatusColors provides if (darkTheme) AppDarkStatusColors else AppLightStatusColors,
        LocalAppSurfaceColors provides if (darkTheme) AppDarkSurfaceColors else AppLightSurfaceColors,
        LocalIsDarkTheme provides darkTheme,
        LocalToggleDarkTheme provides onToggleDarkTheme,
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) AppDarkColorScheme else AppLightColorScheme,
            typography = vazirmatnTypography(vazirmatn),
            content = content,
        )
    }
}

object AppThemeTokens {
    val statusColors: AppStatusColors
        @Composable
        get() = LocalAppStatusColors.current

    val surfaceColors: AppSurfaceColors
        @Composable
        get() = LocalAppSurfaceColors.current
}

/**
 * Vazirmatn ships only Regular (400), Medium (500) and Bold (700) in `composeResources/font`.
 * Every role below maps strictly to one of those three weights so no style silently falls back
 * to a synthesized weight. Numeric roles keep `tnum` for vertically aligned Persian digits.
 */
private fun vazirmatnTypography(fontFamily: FontFamily): Typography {
    return Typography(
        displayLarge = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 36.sp,
            lineHeight = 46.sp,
            fontFeatureSettings = "tnum",
        ),
        displayMedium = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 32.sp,
            lineHeight = 42.sp,
            fontFeatureSettings = "tnum",
        ),
        displaySmall = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 28.sp,
            lineHeight = 38.sp,
            fontFeatureSettings = "tnum",
        ),
        headlineLarge = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 26.sp,
            lineHeight = 36.sp,
            fontFeatureSettings = "tnum",
        ),
        headlineMedium = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            lineHeight = 32.sp,
            fontFeatureSettings = "tnum",
        ),
        headlineSmall = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            lineHeight = 28.sp,
            fontFeatureSettings = "tnum",
        ),
        titleLarge = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            lineHeight = 24.sp,
            fontFeatureSettings = "tnum",
        ),
        titleMedium = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            lineHeight = 23.sp,
            fontFeatureSettings = "tnum",
        ),
        titleSmall = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontFeatureSettings = "tnum",
        ),
        bodyLarge = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 15.sp,
            lineHeight = 24.sp,
            fontFeatureSettings = "tnum",
        ),
        bodyMedium = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            lineHeight = 22.sp,
            fontFeatureSettings = "tnum",
        ),
        bodySmall = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            fontFeatureSettings = "tnum",
        ),
        labelLarge = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontFeatureSettings = "tnum",
        ),
        labelMedium = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontFeatureSettings = "tnum",
        ),
        labelSmall = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontFeatureSettings = "tnum",
        ),
    )
}
