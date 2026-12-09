package org.simpmusic.lyrics.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ReferenceLyricsParserTest {
    private val lyrica = """{"status":"success","data":{"title":"Example Song","artist":"Example Artist","duration":180.0,"timed_lyrics":[{"start_time":1234,"end_time":2345,"text":"one two three"}]}}"""
    private val checkLeaked = """{"error":false,"source":"spotify","syncType":"LINE_SYNCED","lines":[{"startTimeMs":"1234","endTimeMs":"0","words":"one two three","syllables":[]}]}"""

    @Test fun acceptsValidatedLyricaReference() {
        val result = assertNotNull(parseLyricaReference(lyrica, "Example Song", "Example Artist", 180))
        assertEquals("LINE_SYNCED", result.syncType)
        assertEquals("1234", result.lines?.single()?.startTimeMs)
        assertEquals("one two three", result.lines?.single()?.words)
    }

    @Test fun rejectsWrongTrackAndDuration() {
        assertNull(parseLyricaReference(lyrica, "Example Song remix", "Example Artist", 180))
        assertNull(parseLyricaReference(lyrica, "Example Song", "Wrong Artist", 180))
        assertNull(parseLyricaReference(lyrica, "Example Song", "Example Artist", 240))
        assertNull(parseLyricaReference("not-json", "Example Song", "Example Artist", 180))
    }

    @Test fun rejectsPlausibleButDifferentTitlesAndArtists() {
        assertNull(parseLyricaReference(lyrica, "Example Song extra", "Example Artist", 180))
        assertNull(parseLyricaReference(lyrica, "Example Song", "Wrong Artist", 180))
        val multiArtist = lyrica.replace("Example Artist\"", "Example Artist, Example Artist\"")
        assertNotNull(parseLyricaReference(multiArtist, "Example Song", "Example Artist", 180))
    }

    @Test fun acceptsDocumentedCheckLeakedFormat() {
        val result = assertNotNull(parseCheckLeakedTrackReference(checkLeaked))
        assertEquals("1234", result.lines?.single()?.startTimeMs)
        assertEquals("one two three", result.lines?.single()?.words)
    }

    @Test fun rejectsCheckLeakedErrorsOrUnsynced() {
        assertNull(parseCheckLeakedTrackReference(checkLeaked.replace("\"error\":false", "\"error\":true")))
        assertNull(parseCheckLeakedTrackReference(checkLeaked.replace("LINE_SYNCED", "UNSYNCED")))
        assertNull(parseCheckLeakedTrackReference("{}"))
    }
}
