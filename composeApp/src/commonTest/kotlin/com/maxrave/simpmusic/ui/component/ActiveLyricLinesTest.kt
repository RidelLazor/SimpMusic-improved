package com.maxrave.simpmusic.ui.component

import com.maxrave.domain.data.model.metadata.Line
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ActiveLyricLinesTest {
    @Test
    fun concurrentLinesUseTheirOwnEndTimes() {
        fun line(start: String, end: String) = Line(endTimeMs = end, startTimeMs = start, syllables = null, words = "test")
        val lines = listOf(line("1000", "4000"), line("2500", "5000"), line("3000", "6000"), line("3000", "0"))
        assertEquals(emptySet(), activeRichLineIndexes(lines, 999))
        assertEquals(setOf(0, 1, 2), activeRichLineIndexes(lines, 3000))
        assertEquals(setOf(1, 2), activeRichLineIndexes(lines, 4000))
        assertEquals(setOf(2), activeRichLineIndexes(lines, 5000))
        assertEquals(emptySet(), activeRichLineIndexes(lines, 6000))
    }
    @Test
    fun interludeKeepsPreviousLyricAsScrollAnchor() {
        val dots = setOf(3, 7)
        assertNull(heldLyricIndexDuringInterlude(2, dots))
        assertEquals(2, heldLyricIndexDuringInterlude(3, dots))
        assertNull(heldLyricIndexDuringInterlude(4, dots))
        assertEquals(6, heldLyricIndexDuringInterlude(7, dots))
        assertNull(heldLyricIndexDuringInterlude(-1, dots))
        assertNull(heldLyricIndexDuringInterlude(0, setOf(0)))
    }

    @Test
    fun interludeAndSustainedLyricRunTogether() {
        val lines = listOf(
            Line(endTimeMs = "57355", startTimeMs = "46537", words = "<00:49.30>held"),
            Line(endTimeMs = "64696", startTimeMs = "62086", words = "<01:02.08>next"),
        )
        val display = buildDisplayLines(lines, "RICH_SYNCED")
        assertEquals(setOf(1), display.interludeIndices)
        assertEquals("52300", display.lines[1].startTimeMs)
        assertEquals(setOf(0, 1), activeRichLineIndexes(display.lines, 53000))
        assertEquals(setOf(1), activeRichLineIndexes(display.lines, 57355))
        assertEquals(0, heldLyricIndexDuringInterlude(1, display.interludeIndices))
        assertEquals("62086", display.lines[1].endTimeMs)
    }

}
