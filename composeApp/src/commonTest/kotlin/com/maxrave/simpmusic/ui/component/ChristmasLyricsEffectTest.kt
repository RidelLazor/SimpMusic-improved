package com.maxrave.simpmusic.ui.component

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChristmasLyricsEffectTest {
    @Test
    fun recognizesHolidayWordsAndKnownSongTitles() {
        assertTrue(isChristmasSongTitle("All I Want for Christmas Is You"))
        assertTrue(isChristmasSongTitle("Last Christmas (Remastered)"))
        assertTrue(isChristmasSongTitle("Feliz Navidad"))
        assertTrue(isChristmasSongTitle("Santa Tell Me"))
        assertTrue(isChristmasSongTitle("Silent Night"))
        assertTrue(isChristmasSongTitle("Jingle Bell Rock"))
    }

    @Test
    fun doesNotEnableForUnrelatedTracksOrArtistNames() {
        assertFalse(isChristmasSongTitle("Snowfall"))
        assertFalse(isChristmasSongTitle("All I Want Is You"))
        assertFalse(isChristmasSongTitle("Michael Buble"))
        assertFalse(isChristmasSongTitle(""))
    }

    @Test
    fun lyricSeekPercentIsSafeAndClamped() {
        assertEquals(50f, lyricSeekPercent("5000", 10000))
        assertEquals(100f, lyricSeekPercent("15000", 10000))
        assertEquals(0f, lyricSeekPercent("-100", 10000))
        assertNull(lyricSeekPercent("bad", 10000))
        assertNull(lyricSeekPercent("1000", 0))
    }
}
