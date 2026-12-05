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
}
