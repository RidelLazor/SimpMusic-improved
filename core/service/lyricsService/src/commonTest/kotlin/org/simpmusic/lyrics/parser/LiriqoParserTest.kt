package org.simpmusic.lyrics.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertNotNull

class LiriqoParserTest {
    @Test fun keepsSyllableSpacingAndSeparateBackgroundTime() {
        val track = LiriqoTrack(provider="netease", timed=listOf(
            LiriqoLine("terima kasih", 1000, 4000, listOf(LiriqoWord("teri",1000,1500), LiriqoWord("ma",1500,2000), LiriqoWord("kasih",2500,3500))),
            LiriqoLine("again", 3000, 5000, listOf(LiriqoWord("again",3000,5000)), true),
        ))
        val result = assertNotNull(parseLiriqoTrack(track)).lyrics!!
        assertEquals("RICH_SYNCED", result.syncType)
        assertEquals("<00:01.000>teri<00:01.500>ma <00:02.500>kasih", result.lines!![0].words)
        assertEquals("(<00:03.000>again)", result.lines!![1].words)
        assertEquals("5000", result.lines!![1].endTimeMs)
    }
    @Test fun rejectsWrongRecordingAndUncreditedUnison() {
        val unison = """{"videoId":"id","primary":{"provider":"unison_community","title":"Song","artist":"Artist","plain":"hello"}}"""
        assertNull(parseLiriqoResponse(unison,"id","Song","Artist",200))
        val wrong = """{"videoId":"id","primary":{"provider":"netease","title":"Song Remix","artist":"Artist","duration":200,"plain":"hello"}}"""
        assertNull(parseLiriqoResponse(wrong,"id","Song","Artist",200))
    }
    @Test fun malformedWordTimingFallsBackToLines() {
        val track = LiriqoTrack(timed=listOf(LiriqoLine("one two",1000,2000,listOf(LiriqoWord("wrong",1000,1200)))))
        val result = assertNotNull(parseLiriqoTrack(track)).lyrics!!
        assertEquals("LINE_SYNCED", result.syncType)
        assertEquals("one two", result.lines!![0].words)
    }
}
