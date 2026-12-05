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
