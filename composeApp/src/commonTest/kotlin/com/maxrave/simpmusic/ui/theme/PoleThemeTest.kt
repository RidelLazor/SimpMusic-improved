package com.maxrave.simpmusic.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PoleThemeTest {
    private fun contrast(a: Color, b: Color): Float {
        val x = a.luminance()
        val y = b.luminance()
        return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
    }

    @Test fun defaultDarkSurfacesKeepReadableTextAndSeedAccents() {
        val base = darkColorScheme(primary = Color(0xFFD4BBFF))
        val pole = base.withPoleDarkSurfaces()
        assertEquals(base.primary, pole.primary)
        assertTrue(contrast(pole.onBackground, pole.background) >= 4.5f)
        assertTrue(contrast(pole.onSurface, pole.surfaceContainerHigh) >= 4.5f)
        assertTrue(contrast(pole.onSurfaceVariant, pole.surfaceContainer) >= 4.5f)
        assertTrue(pole.surfaceContainer.luminance() > pole.background.luminance())
    }
}
