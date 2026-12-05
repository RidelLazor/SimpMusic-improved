package com.maxrave.simpmusic.ui.component

import com.maxrave.domain.data.model.metadata.Line

/** Only explicit, valid intervals participate; the end boundary is exclusive. */
internal fun activeRichLineIndexes(lines: List<Line>, nowMs: Long): Set<Int> =
    lines.mapIndexedNotNull { index, line ->
        val start = line.startTimeMs.toLongOrNull()
        val end = line.endTimeMs.toLongOrNull()
        index.takeIf { start != null && end != null && end > start && nowMs >= start && nowMs < end }
    }.toSet()

/** Keep the preceding lyric readable while a synthetic interlude is active. */
internal fun heldLyricIndexDuringInterlude(currentIndex: Int, interludeIndexes: Set<Int>): Int? {
    if (currentIndex !in interludeIndexes || currentIndex <= 0) return null
    return (currentIndex - 1).takeUnless { it in interludeIndexes }
}
