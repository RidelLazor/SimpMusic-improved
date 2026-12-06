package com.maxrave.simpmusic.ui.mini_player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MiniPlayerGeometryTest {
    private val screens = listOf(MiniPlayerScreen(0, 0, 1920, 1080), MiniPlayerScreen(-1280, 0, 1280, 1024))

    @Test fun validPositionOnMainDisplay() = assertTrue(miniPlayerPositionVisible(100f, 100f, 400f, 110f, screens))
    @Test fun negativeCoordinatesOnSecondMonitorAreValid() = assertTrue(miniPlayerPositionVisible(-1200f, 200f, 400f, 110f, screens))
    @Test fun disconnectedMonitorFallsBack() = assertFalse(miniPlayerPositionVisible(4000f, 4000f, 400f, 110f, screens))
    @Test fun nearlyInvisiblePositionFallsBack() = assertFalse(miniPlayerPositionVisible(1910f, 100f, 400f, 110f, screens))
    @Test fun invalidPositionsFallBack() {
        assertFalse(miniPlayerPositionVisible(Float.NaN, 0f, 400f, 110f, screens))
        assertFalse(miniPlayerPositionVisible(0f, 0f, Float.POSITIVE_INFINITY, 110f, screens))
        assertFalse(miniPlayerPositionVisible(0f, 0f, 400f, 110f, emptyList()))
    }
    @Test fun invalidOrTooSmallSavedSizesAreRepaired() {
        assertEquals(110f, safeMiniPlayerDimension(Float.NaN, 110f, 100f))
        assertEquals(100f, safeMiniPlayerDimension(56f, 110f, 100f))
        assertEquals(150f, safeMiniPlayerDimension(150f, 110f, 100f))
    }
}
