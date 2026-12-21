package org.example.project.theme

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Guards the `.design-ref/stitch_v2/DESIGN.md` token contract so a future palette edit
 * cannot silently drift the Light/Dark surface ladders or the status containers.
 */
class AppThemeTokensTest {

    @Test
    fun lightSchemeUsesDesignSurfaceLadder() {
        assertEquals(Color(0xFFF4F3EE), AppLightColorScheme.background)
        assertEquals(Color(0xFF344E41), AppLightColorScheme.onBackground)
        assertEquals(Color(0xFFFCFCFA), AppLightColorScheme.surface)
        assertEquals(Color(0xFF344E41), AppLightColorScheme.onSurface)
        assertEquals(Color(0xFFECEAE3), AppLightColorScheme.surfaceVariant)
        assertEquals(Color(0xFF52665B), AppLightColorScheme.onSurfaceVariant)
        assertEquals(Color(0xFF3A5A40), AppLightColorScheme.primary)
        assertEquals(Color(0xFFFFFFFF), AppLightColorScheme.onPrimary)
        assertEquals(Color(0xFFE6ECDF), AppLightColorScheme.primaryContainer)
        assertEquals(Color(0xFF344E41), AppLightColorScheme.onPrimaryContainer)
        assertEquals(Color(0xFF588157), AppLightColorScheme.secondary)
        assertEquals(Color(0xFF070707), AppLightColorScheme.onSecondary)
        assertEquals(Color(0xFF8C4314), AppLightColorScheme.error)
        assertEquals(Color(0xFFFFFFFF), AppLightColorScheme.onError)
        assertEquals(Color(0xFFF6E9DC), AppLightColorScheme.errorContainer)
        assertEquals(Color(0xFF8C4314), AppLightColorScheme.onErrorContainer)
        assertEquals(Color(0xFFDAD7CD), AppLightColorScheme.outlineVariant)
        assertEquals(Color(0xFFB8B4A8), AppLightColorScheme.outline)
    }

    @Test
    fun darkSchemeUsesDesignSurfaceLadder() {
        assertEquals(Color(0xFF161B17), AppDarkColorScheme.background)
        assertEquals(Color(0xFFECEEE9), AppDarkColorScheme.onBackground)
        assertEquals(Color(0xFF202722), AppDarkColorScheme.surface)
        assertEquals(Color(0xFFECEEE9), AppDarkColorScheme.onSurface)
        assertEquals(Color(0xFF2A332C), AppDarkColorScheme.surfaceVariant)
        assertEquals(Color(0xFFA8B5AA), AppDarkColorScheme.onSurfaceVariant)
        assertEquals(Color(0xFF739E72), AppDarkColorScheme.primary)
        assertEquals(Color(0xFF111812), AppDarkColorScheme.onPrimary)
        assertEquals(Color(0xFF223426), AppDarkColorScheme.primaryContainer)
        assertEquals(Color(0xFF9BC497), AppDarkColorScheme.onPrimaryContainer)
        assertEquals(Color(0xFF9BC497), AppDarkColorScheme.secondary)
        assertEquals(Color(0xFF111812), AppDarkColorScheme.onSecondary)
        assertEquals(Color(0xFFF28B82), AppDarkColorScheme.error)
        assertEquals(Color(0xFF3D2220), AppDarkColorScheme.onError)
        assertEquals(Color(0xFF3D2220), AppDarkColorScheme.errorContainer)
        assertEquals(Color(0xFFF28B82), AppDarkColorScheme.onErrorContainer)
        assertEquals(Color(0xFF364239), AppDarkColorScheme.outlineVariant)
        assertEquals(Color(0xFF435246), AppDarkColorScheme.outline)
    }

    @Test
    fun surfaceTokensExposeCompleteLaddersForBothThemes() {
        assertEquals(Color(0xFFF4F3EE), AppLightSurfaceColors.canvas)
        assertEquals(Color(0xFFFCFCFA), AppLightSurfaceColors.card)
        assertEquals(Color(0xFFEFECE2), AppLightSurfaceColors.cardPure)
        assertEquals(Color(0xFFECEAE3), AppLightSurfaceColors.tile)
        assertEquals(Color(0xFFF7F6F2), AppLightSurfaceColors.input)
        assertEquals(Color(0xFFDAD7CD), AppLightSurfaceColors.outline)
        assertEquals(Color(0xFFB8B4A8), AppLightSurfaceColors.outlineStrong)
        assertEquals(Color(0xFF161B17), AppDarkSurfaceColors.canvas)
        assertEquals(Color(0xFF202722), AppDarkSurfaceColors.card)
        assertEquals(Color(0xFF242C26), AppDarkSurfaceColors.cardPure)
        assertEquals(Color(0xFF2A332C), AppDarkSurfaceColors.tile)
        assertEquals(Color(0xFF2A332C), AppDarkSurfaceColors.input)
        assertEquals(Color(0xFF364239), AppDarkSurfaceColors.outline)
        assertEquals(Color(0xFF435246), AppDarkSurfaceColors.outlineStrong)
        assertEquals(AppLightSurfaceColors, DefaultAppSurfaceColors)
        assertEquals(AppLightSurfaceColors, AppSurfaceColors())
    }

    @Test
    fun lightStatusContainersAreBorderless() {
        assertNull(AppLightStatusColors.criticalBorder)
        assertNull(AppLightStatusColors.lowBorder)
        assertNull(AppLightStatusColors.healthyBorder)
        assertEquals(Color(0xFFF6E9DC), AppLightStatusColors.criticalContainer)
        assertEquals(Color(0xFF8C4314), AppLightStatusColors.criticalContent)
        assertEquals(Color(0xFFEFE9DF), AppLightStatusColors.lowContainer)
        assertEquals(Color(0xFF6D542E), AppLightStatusColors.lowContent)
        assertEquals(Color(0xFFE6ECDF), AppLightStatusColors.healthyContainer)
        assertEquals(Color(0xFF344E41), AppLightStatusColors.healthyContent)
        assertEquals(Color(0xFF52665B), AppLightStatusColors.mutedText)
    }

    @Test
    fun darkStatusContainersCarryCrispBorders() {
        assertNotNull(AppDarkStatusColors.criticalBorder)
        assertNotNull(AppDarkStatusColors.lowBorder)
        assertNotNull(AppDarkStatusColors.healthyBorder)
        assertEquals(Color(0xFF3D2220), AppDarkStatusColors.criticalContainer)
        assertEquals(Color(0xFFF28B82), AppDarkStatusColors.criticalContent)
        assertEquals(Color(0xFF6B3430), AppDarkStatusColors.criticalBorder)
        assertEquals(Color(0xFF2F2921), AppDarkStatusColors.lowContainer)
        assertEquals(Color(0xFFD6B88D), AppDarkStatusColors.lowContent)
        assertEquals(Color(0xFF574B3A), AppDarkStatusColors.lowBorder)
        assertEquals(Color(0xFF223426), AppDarkStatusColors.healthyContainer)
        assertEquals(Color(0xFF9BC497), AppDarkStatusColors.healthyContent)
        assertEquals(Color(0xFF3D5B42), AppDarkStatusColors.healthyBorder)
        assertEquals(Color(0xFFA8B5AA), AppDarkStatusColors.mutedText)
    }
}
