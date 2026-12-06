package com.maxrave.simpmusic.ui.component

import com.maxrave.domain.data.model.metadata.Line
import com.maxrave.simpmusic.extension.parseRichSyncWords
import com.maxrave.simpmusic.extension.richSyncText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BackingVocalsTest {
    private fun line(text: String) = Line(startTimeMs = "1000", endTimeMs = "4000", words = text)

    @Test fun standaloneAndMalformed() {
        assertEquals("all gonna die", backingVocalText("<00:01.00>(all <00:02.00>gonna die)"))
        assertNull(backingVocalText("lead (aside)"))
        assertNull(backingVocalText("(nested (aside))"))
        assertNull(backingVocalText("()"))
        assertEquals("lead" to "aside", splitTrailingBackingVocal("lead (aside)"))
        assertNull(splitTrailingBackingVocal("lead (aside) more"))
    }

    @Test fun parentDoesNotCrossDotsOrMissingLead() {
        val rows = listOf(line("lead"), line("(echo)"), line("•"), line("(orphan)"))
        assertNull(backingVocalParent(rows, 0, setOf(2)))
        assertEquals(0, backingVocalParent(rows, 1, setOf(2)))
        assertNull(backingVocalParent(rows, 3, setOf(2)))
    }

    @Test fun timedFragmentsRetainTheirBoundaries() {
        val parsed = parseRichSyncWords("<00:01.00>ter<00:01.20>ima <00:02.00>(oh <00:02.30>yeah)", "1000", "3000")!!
        val (lead, backing) = splitRichBackingVocal(parsed)!!
        assertEquals("terima", lead.words.richSyncText())
        assertEquals("oh yeah", backing.words.richSyncText())
        assertEquals(listOf(1000L, 1200L), lead.words.map { it.startTimeMs })
        assertEquals(listOf(2000L, 2300L), backing.words.map { it.startTimeMs })
        assertEquals(2000L, lead.lineEndTimeMs)
        assertEquals(3000L, backing.lineEndTimeMs)
    }
    @Test fun dotsRemainTimedBeforeDelayedBacking() {
        val rows = listOf(
            Line(startTimeMs = "1000", endTimeMs = "9000", words = "<00:01.00>lead"),
            Line(startTimeMs = "8000", endTimeMs = "9500", words = "<00:08.00>(echo)"),
        )
        val display = buildDisplayLines(rows, "RICH_SYNCED")
        assertEquals(setOf(1), display.interludeIndices)
        assertEquals(0, backingVocalParent(display.lines, 2, display.interludeIndices))
        assertEquals(setOf(0, 1), activeRichLineIndexes(display.lines, 5000))
    }

    @Test fun unwrapDoesNotLoseSyllableTiming() {
        val parsed = parseRichSyncWords("<00:01.00>(ter<00:01.20>ima)", "1000", "2000")!!
        val result = unwrapRichBackingVocal(parsed)
        assertEquals("terima", result.words.richSyncText())
        assertEquals(listOf(1000L, 1200L), result.words.map { it.startTimeMs })
    }
    @Test fun inlineBackingKeepsLeadAndEchoAsSeparateTimedText() {
        val parsed = parseRichSyncWords(
            "<00:01.00>Dinda <00:01.30>jangan <00:01.60>marah-marah <00:02.50>(Dinda <00:02.70>jangan <00:03.00>marah)",
            "1000", "4000",
        )!!
        val (lead, backing) = splitRichBackingVocal(parsed)!!
        assertEquals("Dinda jangan marah-marah", lead.words.richSyncText())
        assertEquals("Dinda jangan marah", backing.words.richSyncText())
        assertEquals(2500L, lead.lineEndTimeMs)
        assertEquals(listOf(2500L, 2700L, 3000L), backing.words.map { it.startTimeMs })
    }
}
