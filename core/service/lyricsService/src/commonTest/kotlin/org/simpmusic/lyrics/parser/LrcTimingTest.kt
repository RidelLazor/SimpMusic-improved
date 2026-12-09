package org.simpmusic.lyrics.parser

import kotlin.test.Test
import kotlin.test.assertEquals

class LrcTimingTest {
    @Test fun hundredthsAndMillisecondsHaveCorrectUnits() {
        val lyrics = parseSyncedLyrics("[00:27.12]Hello\n[00:28.123]World").lyrics
        assertEquals(listOf("27120", "28123"), lyrics?.lines?.map { it.startTimeMs })
        assertEquals(listOf("Hello", "World"), lyrics?.lines?.map { it.words })
    }
}
