package com.maxrave.simpmusic.viewModel

import com.maxrave.domain.data.model.metadata.Lyrics
import kotlin.math.abs

private data class TimedFragment(val timeMs: Long, val text: String)
private val fragmentTimestamp = Regex("""<(\d{1,2}):(\d{2})\.(\d{2,3})>""")

/**
 * Use BetterLyrics' original word boundaries and separate vocal lines only when the complete
 * timed fragment sequence proves it is the same recording as the SimpMusic copy. Old shared
 * copies inserted spaces between every fragment, losing boundaries irreversibly. Never guess
 * boundaries from language or from a different lyric: keep the SimpMusic copy on any mismatch.
 * The original provider id and vote remain attached to the displayed copy.
 */
internal fun reconcileSimpMusicRichSync(original: Lyrics, reference: Lyrics): Lyrics? {
    if (original.syncType != "RICH_SYNCED" || reference.syncType != "RICH_SYNCED") return null
    val oldFragments = original.timedFragments() ?: return null
    val newFragments = reference.timedFragments() ?: return null
    if (oldFragments.size < 4 || oldFragments.size != newFragments.size) return null
    if (oldFragments.zip(newFragments).any { (old, fresh) ->
            old.text != fresh.text || abs(old.timeMs - fresh.timeMs) > 20L
        }) return null
    return original.copy(lines = reference.lines)
}

private fun Lyrics.timedFragments(): List<TimedFragment>? {
    val source = lines?.takeIf { it.isNotEmpty() } ?: return null
    val fragments = mutableListOf<TimedFragment>()
    for (line in source) {
        val matches = fragmentTimestamp.findAll(line.words).toList()
        // Untimed/extra content means a complete comparison is impossible.
        if (matches.isEmpty() || line.words.substring(0, matches.first().range.first).isNotBlank()) return null
        matches.forEachIndexed { index, match ->
            val (minutes, seconds, fraction) = match.destructured
            val ms = minutes.toLong() * 60_000L + seconds.toLong() * 1_000L +
                fraction.toLong() * if (fraction.length == 2) 10L else 1L
            val end = matches.getOrNull(index + 1)?.range?.first ?: line.words.length
            val text = line.words.substring(match.range.last + 1, end).filterNot { it.isWhitespace() }
            if (text.isEmpty()) return null
            fragments += TimedFragment(ms, text)
        }
    }
    return fragments.sortedWith(compareBy<TimedFragment> { it.timeMs }.thenBy { it.text })
}

/**
 * Recover word boundaries from an independently sourced plain or line-synced transcription.
 * This never imports that transcription's words or timing: a whole line must match after removing
 * spaces, punctuation and case, and every proposed boundary must fall between timed fragments.
 * Require two unambiguous matches before changing anything, and leave mismatched lines untouched.
 */
internal fun restoreRichSyncWordBoundaries(original: Lyrics, reference: Lyrics): Lyrics? {
    if (original.syncType != "RICH_SYNCED") return null
    val originalLines = original.lines ?: return null
    val referenceLines = reference.lines ?: return null

    data class Reference(val key: String, val boundaries: Set<Int>)
    fun referenceOf(text: String): Reference? {
        val clean = fragmentTimestamp.replace(text, "").trim()
        var chars = 0
        var pendingSpace = false
        val boundaries = mutableSetOf<Int>()
        val key = StringBuilder()
        for (char in clean) {
            if (char.isWhitespace()) {
                if (chars > 0) pendingSpace = true
            } else if (char.isLetterOrDigit()) {
                if (pendingSpace && chars > 0) boundaries += chars
                pendingSpace = false
                key.append(char.lowercaseChar())
                chars++
            }
        }
        if (chars < 12 || boundaries.size < 2) return null
        return Reference(key.toString(), boundaries)
    }

    // Several sources break a single sung line into smaller lines. Combining up to three adjacent
    // lines permits an exact textual match without taking any of the reference's line timings.
    val candidates = mutableMapOf<String, MutableSet<Set<Int>>>()
    for (i in referenceLines.indices) {
        for (count in 1..3) {
            if (i + count > referenceLines.size) break
            val text = referenceLines.subList(i, i + count).joinToString(" ") { it.words }
            referenceOf(text)?.let { candidate ->
                candidates.getOrPut(candidate.key) { mutableSetOf() }.add(candidate.boundaries)
            }
        }
    }

    var matched = 0
    var changed = false
    val repaired = originalLines.map { line ->
        val matches = fragmentTimestamp.findAll(line.words).toList()
        if (matches.size < 4 || line.words.substring(0, matches.first().range.first).isNotBlank()) return@map line
        val texts = matches.mapIndexed { index, match ->
            val end = matches.getOrNull(index + 1)?.range?.first ?: line.words.length
            line.words.substring(match.range.last + 1, end).trim()
        }
        // Whitespace inside a fragment may itself be a real word boundary; never alter it.
        if (texts.any { it.isBlank() || it.any(Char::isWhitespace) }) return@map line
        val key = texts.joinToString("") { part ->
            part.filter(Char::isLetterOrDigit).lowercase()
        }
        val options = candidates[key] ?: return@map line
        if (options.size != 1) return@map line
        val boundaries = options.single()
        var charIndex = 0
        val starts = texts.map { text ->
            val start = charIndex
            charIndex += text.count(Char::isLetterOrDigit)
            start
        }.toSet()
        // Splitting a timed fragment would invent timing, so reject that line instead.
        if (!starts.containsAll(boundaries)) return@map line
        matched++
        val words = buildString {
            var position = 0
            matches.forEachIndexed { index, match ->
                if (position in boundaries) append(' ')
                append(match.value)
                append(texts[index])
                position += texts[index].count(Char::isLetterOrDigit)
            }
        }
        if (words != line.words) changed = true
        line.copy(words = words)
    }
    return if (matched >= 2 && changed) original.copy(lines = repaired) else null
}
