package com.maxrave.simpmusic.viewModel

import com.maxrave.domain.data.model.metadata.Line
import com.maxrave.domain.data.model.metadata.Lyrics
import com.maxrave.domain.data.model.metadata.SimpMusicLyrics
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class RichSyncReconciliationTest {
    private fun line(start: String, words: String) = Line("0", start, emptyList(), words)
    private val original = Lyrics(
        lines = listOf(line("9300", "<00:09.30>A <00:09.44>da <00:09.57>sa <00:09.92>ran <00:10.21>ku <00:10.54>de <00:10.81>ngar")),
        syncType = "RICH_SYNCED", id = "original-id", simpMusicLyrics = SimpMusicLyrics("id", 5),
    )
    private val better = Lyrics(
        lines = listOf(line("9306", "<00:09.30>A<00:09.44>da <00:09.57>sa<00:09.92>ran <00:10.21>ku<00:10.54>de<00:10.81>ngar")),
        syncType = "RICH_SYNCED", id = "reference-id",
    )

    @Test fun repairsSpacingButKeepsSimpMusicIdentity() {
        val result = assertNotNull(reconcileSimpMusicRichSync(original, better))
        assertEquals(better.lines, result.lines)
        assertEquals(original.id, result.id)
        assertEquals(original.simpMusicLyrics, result.simpMusicLyrics)
    }

    @Test fun independentlyTimedBackgroundCanBecomeItsOwnLine() {
        val old = original.copy(lines = listOf(line("1000", "<00:01.00>one <00:02.00>two <00:01.50>(echo) <00:03.00>end")))
        val ref = better.copy(lines = listOf(line("1000", "<00:01.00>one <00:02.00>two <00:03.00>end"), line("1500", "<00:01.50>(echo)")))
        assertEquals(ref.lines, assertNotNull(reconcileSimpMusicRichSync(old, ref)).lines)
    }

    @Test fun refusesDifferentTextTimingAndIncompleteContent() {
        val wrongText = better.copy(lines = listOf(line("9306", better.lines!!.first().words.replace("ngar", "no"))))
        val wrongTime = better.copy(lines = listOf(line("9306", better.lines!!.first().words.replace("00:09.44", "00:09.49"))))
        assertNull(reconcileSimpMusicRichSync(original, wrongText))
        assertNull(reconcileSimpMusicRichSync(original, wrongTime))
        assertNull(reconcileSimpMusicRichSync(original, better.copy(lines = better.lines!! + line("11000", "unmarked text"))))
        assertNull(reconcileSimpMusicRichSync(original, better.copy(syncType = "LINE_SYNCED")))
    }

    @Test fun toleratesSmallRoundingDifferences() {
        val near = better.copy(lines = listOf(line("9306", better.lines!!.first().words.replace("00:09.44", "00:09.45"))))
        assertNotNull(reconcileSimpMusicRichSync(original, near))
    }

    @Test fun repairsKangenSpacingWithoutChangingFragmentTimesOrText() {
        val bad = original.copy(lines = listOf(
            line("15253", "<00:15.25>Ku <00:15.52>teri <00:15.72>ma <00:16.17>su <00:16.58>rat <00:16.85>mu, <00:17.73>telah <00:17.95>ku <00:18.36>ba <00:18.66>ca, <00:19.56>dan <00:19.76>a <00:20.16>ku <00:20.41>me <00:20.86>nger <00:21.33>ti"),
            line("22429", "<00:22.42>Be <00:22.68>ta <00:22.90>pa <00:23.11>me <00:23.34>rin <00:23.78>du <00:24.04>nya <00:25.14>di <00:25.59>ri <00:25.79>mu"),
        ))
        val reference = better.copy(syncType = "LINE_SYNCED", lines = listOf(
            line("53780", "Kuterima suratmu, telah kubaca dan aku mengerti"),
            line("61550", "Betapa merindunya dirimu"),
        ))
        val result = assertNotNull(restoreRichSyncWordBoundaries(bad, reference))
        assertEquals("<00:15.25>Ku<00:15.52>teri<00:15.72>ma <00:16.17>su<00:16.58>rat<00:16.85>mu, <00:17.73>telah <00:17.95>ku<00:18.36>ba<00:18.66>ca, <00:19.56>dan <00:19.76>a<00:20.16>ku <00:20.41>me<00:20.86>nger<00:21.33>ti", result.lines!![0].words)
        assertEquals("<00:22.42>Be<00:22.68>ta<00:22.90>pa <00:23.11>me<00:23.34>rin<00:23.78>du<00:24.04>nya <00:25.14>di<00:25.59>ri<00:25.79>mu", result.lines!![1].words)
        assertEquals(bad.lines!!.map { it.startTimeMs }, result.lines!!.map { it.startTimeMs })
        assertEquals(bad.id, result.id)
        assertEquals(bad.simpMusicLyrics, result.simpMusicLyrics)
    }

    @Test fun boundaryRepairRejectsMismatchesAndAmbiguity() {
        val first = line("1000", "<00:01.00>sun <00:01.20>set <00:01.40>near <00:01.60>the <00:01.80>river")
        val second = line("2000", "<00:02.00>silver <00:02.20>lights <00:02.40>fill <00:02.60>the <00:02.80>sky")
        val bad = original.copy(lines = listOf(first, second))
        val reference = better.copy(syncType = "LINE_SYNCED", lines = listOf(
            line("3000", "sunset near the river"), line("4000", "silver lights fill the sky"),
        ))
        assertNotNull(restoreRichSyncWordBoundaries(bad, reference))
        assertNull(restoreRichSyncWordBoundaries(bad, reference.copy(lines = reference.lines!!.take(1))))
        val ambiguous = reference.copy(lines = reference.lines!! + line("5000", "sun set near the river"))
        assertNull(restoreRichSyncWordBoundaries(bad, ambiguous))
        val mismatch = reference.copy(lines = reference.lines!!.map { it.copy(words = "not the same lyric") })
        assertNull(restoreRichSyncWordBoundaries(bad, mismatch))
        val splitInsideFragment = reference.copy(lines = listOf(line("0", "sunset near the ri ver"), reference.lines!![1]))
        assertNull(restoreRichSyncWordBoundaries(bad, splitInsideFragment))
    }
}
