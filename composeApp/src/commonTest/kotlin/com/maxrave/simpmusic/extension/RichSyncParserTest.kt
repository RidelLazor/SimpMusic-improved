package com.maxrave.simpmusic.extension

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class RichSyncParserTest {
    @Test
    fun retainsSpacesButNotBetweenSyllables() {
        val line = assertNotNull(parseRichSyncWords("<00:01.00>my <00:01.50>ti<00:02.00>me", "1000", "3000"))
        assertEquals("my time", line.words.richSyncText())
        assertEquals(listOf(false, true, false), line.words.map { it.spaceBefore })
        assertEquals(listOf(1000L, 1500L, 2000L), line.words.map { it.startTimeMs })
    }

    @Test
    fun supportsWhitespaceAfterTimestamps() {
        val line = assertNotNull(parseRichSyncWords("<00:01.00> hello<00:02.00> world", "1000", "3000"))
        assertEquals("hello world", line.words.richSyncText())
    }
}
