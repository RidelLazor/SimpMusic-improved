package org.simpmusic.lyrics.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class BetterLyricsParsingTest {
    @Test
    fun preservesSyllableBoundariesAndBackgroundTimings() {
        val ttml = """
            <p begin="0:01.000" end="0:04.000"><span begin="0:01.000" end="0:01.500">my</span> <span begin="0:01.500" end="0:02.000">ti</span><span begin="0:02.000" end="0:03.000">me</span><span ttm:role="x-bg"><span begin="0:02.500" end="0:05.000">echo</span></span></p>
            <p begin="0:03.000" end="0:06.000"><span begin="0:03.000" end="0:06.000">next</span></p>
        """.trimIndent()
        val lyrics = assertNotNull(parseTtmlLyrics(ttml).lyrics)
        val lines = assertNotNull(lyrics.lines)
        assertEquals("RICH_SYNCED", lyrics.syncType)
        assertEquals(listOf("1000", "2500", "3000"), lines.map { it.startTimeMs })
        assertEquals(listOf("4000", "5000", "6000"), lines.map { it.endTimeMs })
        assertEquals("<00:01.00>my <00:01.50>ti<00:02.00>me", lines[0].words)
        assertEquals("<00:02.50>echo", lines[1].words)
    }
}
