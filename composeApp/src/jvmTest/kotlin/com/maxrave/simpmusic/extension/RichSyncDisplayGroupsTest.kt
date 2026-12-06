package com.maxrave.simpmusic.extension

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RichSyncDisplayGroupsTest {
    @Test fun longSingleTimestampPhraseCanWrapAtEachRealWord() {
        val line = parseRichSyncWords("<01:36.324>One long fragment can contain many ordinary words that need to wrap", "96324", "99273")!!
        val groups = richSyncDisplayGroups(line.words)
        assertEquals(listOf("One", "long", "fragment", "can", "contain", "many", "ordinary", "words", "that", "need", "to", "wrap"), groups.map { group -> group.joinToString("") { it.text } })
        assertTrue(groups.flatten().all { it.timingIndex == 0 })
        assertEquals("One long fragment can contain many ordinary words that need to wrap", line.words.richSyncText())
    }

    @Test fun syllablesStayAttachedButInternalSpacesCreateBreaks() {
        val words = listOf(WordTiming("teri", 100, false), WordTiming("ma", 200, false), WordTiming(" kasih banyak", 300, false))
        val groups = richSyncDisplayGroups(words)
        assertEquals(listOf("terima", "kasih", "banyak"), groups.map { group -> group.joinToString("") { it.text } })
        assertEquals(listOf(0, 1), groups.first().map { it.timingIndex })
    }

    @Test fun splitPiecesAdvanceAcrossTheOriginalTimingRatherThanRestarting() {
        val pieces = richSyncDisplayGroups(listOf(WordTiming("one two", 100, false))).flatten()
        assertEquals(0f, richSyncPieceProgress(0f, pieces[0]))
        assertEquals(1f, richSyncPieceProgress(0.5f, pieces[0]))
        assertEquals(0f, richSyncPieceProgress(0.5f, pieces[1]))
        assertEquals(1f, richSyncPieceProgress(1f, pieces[1]))
    }
}
