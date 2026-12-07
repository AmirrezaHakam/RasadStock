package org.example.project.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import org.jetbrains.compose.resources.Font
import org.example.project.generated.resources.Res
import org.example.project.generated.resources.vazirmatn_bold
import org.example.project.generated.resources.vazirmatn_medium
import org.example.project.generated.resources.vazirmatn_regular

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val vazirmatn = FontFamily(
        Font(Res.font.vazirmatn_regular, FontWeight.Normal),
        Font(Res.font.vazirmatn_medium, FontWeight.Medium),
        Font(Res.font.vazirmatn_bold, FontWeight.Bold),
    )

    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Rtl,
        LocalAppStatusColors provides DefaultAppStatusColors,
    ) {
        MaterialTheme(
            colorScheme = AppLightColorScheme,
            typography = vazirmatnTypography(vazirmatn),
            content = content,
        )
    }
}

object AppThemeTokens {
    val statusColors: AppStatusColors
        @Composable
        get() = LocalAppStatusColors.current
}

private fun vazirmatnTypography(fontFamily: FontFamily): Typography {
    val base = Typography()
    return Typography(
        displayLarge = base.displayLarge.withFontFamily(fontFamily),
        displayMedium = base.displayMedium.withFontFamily(fontFamily),
        displaySmall = base.displaySmall.withFontFamily(fontFamily),
        headlineLarge = base.headlineLarge.withFontFamily(fontFamily),
        headlineMedium = base.headlineMedium.withFontFamily(fontFamily),
        headlineSmall = base.headlineSmall.withFontFamily(fontFamily),
        titleLarge = base.titleLarge.withFontFamily(fontFamily),
        titleMedium = base.titleMedium.withFontFamily(fontFamily),
        titleSmall = base.titleSmall.withFontFamily(fontFamily),
        bodyLarge = base.bodyLarge.withFontFamily(fontFamily),
        bodyMedium = base.bodyMedium.withFontFamily(fontFamily),
        bodySmall = base.bodySmall.withFontFamily(fontFamily),
        labelLarge = base.labelLarge.withFontFamily(fontFamily),
        labelMedium = base.labelMedium.withFontFamily(fontFamily),
        labelSmall = base.labelSmall.withFontFamily(fontFamily),
    )
}

private fun TextStyle.withFontFamily(fontFamily: FontFamily): TextStyle =
    copy(fontFamily = fontFamily)
