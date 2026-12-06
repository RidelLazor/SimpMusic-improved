package com.maxrave.simpmusic.extension

import com.maxrave.domain.extension.decodeHtmlEntities

/**
 * Represents a single word with its timing information for rich sync lyrics
 */
data class WordTiming(
    val text: String,
    val startTimeMs: Long,
    val spaceBefore: Boolean = true,
)

/**
 * Represents a parsed rich sync line with all word timings
 */
data class ParsedRichSyncLine(
    val words: List<WordTiming>,
    val lineStartTimeMs: Long,
    val lineEndTimeMs: Long,
)

/**
 * Parses rich sync lyrics format into word-level timing data
 *
 * Expected format: <MM:SS.mm> word <MM:SS.mm> word ...
 * Example: <00:16.62> Và <00:16.64> em <00:16.68> nói
 *
 * @param words The rich sync string containing timestamps and words
 * @param lineStartTimeMs The start time of the line as a string
 * @param lineEndTimeMs The end time of the line as a string
 * @return ParsedRichSyncLine if parsing succeeds, null if parsing fails or input is invalid
 */
fun parseRichSyncWords(
    words: String,
    lineStartTimeMs: String,
    lineEndTimeMs: String,
): ParsedRichSyncLine? {
    // Handle edge cases
    if (words.isBlank()) {
        println("[parseRichSyncWords] Input is blank")
        return null
    }

    println("[parseRichSyncWords] Input preview: ${words.take(100)}")

    // Strategy: Find all timestamps first, then extract text between them
    // Regex to match timestamp only: <MM:SS.mm> or <MM:SS.mmm>
    val timestampRegex = Regex("""<(\d{2}):(\d{2})\.(\d{2,3})>""")

    val wordTimings = mutableListOf<WordTiming>()

    // Find all timestamp matches with their positions
    val timestamps = timestampRegex.findAll(words).toList()

    var previousEndedWithSpace = false
    timestamps.forEachIndexed { index, match ->
        val (minutes, seconds, fraction) = match.destructured

        // Convert time to milliseconds
        // If 2 digits (centiseconds): multiply by 10 to get ms (e.g., 62 -> 620ms)
        // If 3 digits (milliseconds): use as-is (e.g., 620 -> 620ms)
        val fractionMs = fraction.toLongOrNull() ?: 0L
        val timeMs =
            (minutes.toLongOrNull() ?: 0L) * 60000L +
                (seconds.toLongOrNull() ?: 0L) * 1000L +
                if (fraction.length == 2) fractionMs * 10L else fractionMs

        // Extract text after this timestamp until the next timestamp (or end of string)
        val startPos = match.range.last + 1
        val endPos =
            if (index < timestamps.size - 1) {
                timestamps[index + 1].range.first
            } else {
                words.length
            }

        // Both leading and trailing whitespace carry the word boundary. A timestamp
        // alone does not: it may mark the next syllable of the same word.
        val fragment = decodeHtmlEntities(words.substring(startPos, endPos))
        val text = fragment.trim()
        if (text.isNotEmpty()) {
            wordTimings.add(
                WordTiming(
                    text = text,
                    startTimeMs = timeMs,
                    spaceBefore = wordTimings.isNotEmpty() &&
                        (previousEndedWithSpace || fragment.first().isWhitespace()),
                ),
            )
        }
        if (fragment.isNotEmpty()) previousEndedWithSpace = fragment.last().isWhitespace()

    }

    // If no valid words were parsed, return null (fallback to LINE_SYNCED)
    if (wordTimings.isEmpty()) {
        println("[parseRichSyncWords] No words matched the regex")
        return null
    }

    println("[parseRichSyncWords] Successfully parsed ${wordTimings.size} words")

    // Parse line timing
    val lineStart = lineStartTimeMs.toLongOrNull() ?: 0L
    val lineEnd = lineEndTimeMs.toLongOrNull() ?: Long.MAX_VALUE

    return ParsedRichSyncLine(
        words = wordTimings,
        lineStartTimeMs = lineStart,
        lineEndTimeMs = lineEnd,
    )
}
/** Reconstruct the source text without introducing spaces between timed syllables. */
fun List<WordTiming>.richSyncText(): String = buildString {
    this@richSyncText.forEachIndexed { index, word ->
        if (index > 0 && word.spaceBefore) append(' ')
        append(word.text)
    }
}

/**
 * A drawable piece of a timed fragment. Offsets are UTF-16 indices in the original fragment;
 * they let the renderer continue the *same* wipe across whitespace-induced line wraps.
 */
internal data class RichSyncDisplayPiece(
    val timingIndex: Int,
    val text: String,
    val startOffset: Int,
    val sourceLength: Int,
)

/**
 * Build wrap opportunities at actual spaces, including spaces *inside* a timestamped fragment.
 * Adjacent timed syllables without a space stay in the same unbreakable word group. No timing data
 * is changed or invented: pieces keep their source timing index and original character offsets.
 */
internal fun richSyncDisplayGroups(words: List<WordTiming>): List<List<RichSyncDisplayPiece>> {
    val groups = mutableListOf<MutableList<RichSyncDisplayPiece>>()
    words.forEachIndexed { timingIndex, word ->
        var position = 0
        var hasPiece = false
        while (position < word.text.length) {
            var skippedSpace = false
            while (position < word.text.length && word.text[position].isWhitespace()) {
                skippedSpace = true
                position++
            }
            if (position == word.text.length) break
            val start = position
            while (position < word.text.length && !word.text[position].isWhitespace()) position++
            val breakBefore = skippedSpace || (hasPiece || word.spaceBefore)
            if (groups.isEmpty() || breakBefore) groups.add(mutableListOf())
            groups.last().add(RichSyncDisplayPiece(timingIndex, word.text.substring(start, position), start, word.text.length))
            hasPiece = true
        }
    }
    return groups
}

/** Fraction of the original timed fragment's wipe that has reached this display piece. */
internal fun richSyncPieceProgress(progress: Float, piece: RichSyncDisplayPiece): Float =
    ((progress.coerceIn(0f, 1f) * piece.sourceLength - piece.startOffset) / piece.text.length).coerceIn(0f, 1f)
