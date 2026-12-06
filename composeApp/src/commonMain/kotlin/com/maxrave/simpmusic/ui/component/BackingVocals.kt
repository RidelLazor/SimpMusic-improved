package com.maxrave.simpmusic.ui.component

import com.maxrave.domain.data.model.metadata.Line
import com.maxrave.simpmusic.extension.ParsedRichSyncLine
import com.maxrave.simpmusic.extension.WordTiming
import com.maxrave.simpmusic.ui.screen.player.content.stripRichSyncTimestamps

/** Only a complete, non-empty parenthesized line is a separate backing-vocal row. */
internal fun backingVocalText(text: String): String? {
    val clean = text.stripRichSyncTimestamps().trim()
    if (!clean.startsWith('(') || !clean.endsWith(')')) return null
    val inner = clean.substring(1, clean.length - 1).trim()
    return inner.takeIf { it.isNotEmpty() && '(' !in it && ')' !in it }
}

/** Split a trailing parenthesized aside, leaving malformed or nested punctuation unchanged. */
internal fun splitTrailingBackingVocal(text: String): Pair<String, String>? {
    val trimmed = text.trimEnd()
    if (!trimmed.endsWith(')')) return null
    val open = trimmed.lastIndexOf('(')
    if (open <= 0) return null
    val lead = trimmed.substring(0, open).trimEnd()
    val backing = trimmed.substring(open + 1, trimmed.length - 1).trim()
    if (lead.isEmpty() || backing.isEmpty() || '(' in lead || ')' in lead || '(' in backing || ')' in backing) return null
    return lead to backing
}

/**
 * Partition only a simple trailing aside. Every fragment keeps its original timestamp and
 * spaceBefore flag; when a marker shares a fragment, both halves retain that marker's time.
 * The lead's end is the first backing timestamp, matching its original next-fragment boundary.
 */
internal fun splitRichBackingVocal(line: ParsedRichSyncLine): Pair<ParsedRichSyncLine, ParsedRichSyncLine>? {
    val text = line.words.joinToString("") { it.text }
    if (!text.endsWith(')') || text.count { it == '(' } != 1 || text.count { it == ')' } != 1) return null
    val lead = mutableListOf<WordTiming>()
    val backing = mutableListOf<WordTiming>()
    var inside = false
    for (word in line.words) {
        val before = StringBuilder()
        val after = StringBuilder()
        for (ch in word.text) {
            when (ch) {
                '(' -> inside = true
                ')' -> inside = false
                else -> if (inside) after.append(ch) else before.append(ch)
            }
        }
        if (before.isNotEmpty()) lead += word.copy(text = before.toString().trimEnd())
        if (after.isNotEmpty()) backing += word.copy(text = after.toString().trim(), spaceBefore = backing.isNotEmpty() && word.spaceBefore)
    }
    if (lead.isEmpty() || backing.isEmpty() || lead.any { it.text.isEmpty() } || backing.any { it.text.isEmpty() }) return null
    return line.copy(words = lead, lineEndTimeMs = backing.first().startTimeMs) to line.copy(words = backing)
}

/** An interlude between the lead and backing must remain timed and visible. */
internal fun backingVocalParent(lines: List<Line>, index: Int, interludes: Set<Int>): Int? {
    if (index <= 0 || index in interludes || backingVocalText(lines[index].words) == null) return null
    val parent = if (index - 1 in interludes) index - 2 else index - 1
    return parent.takeIf { it >= 0 && it !in interludes && backingVocalText(lines[it].words) == null }
}

/** Remove only enclosing parentheses; retain all timed syllables and their spacing. */
internal fun unwrapRichBackingVocal(line: ParsedRichSyncLine): ParsedRichSyncLine {
    val words = line.words.toMutableList()
    if (words.isEmpty()) return line
    words[0] = words[0].copy(text = words[0].text.removePrefix("("))
    val last = words.lastIndex
    words[last] = words[last].copy(text = words[last].text.removeSuffix(")"))
    return line.copy(words = words.filter { it.text.isNotEmpty() })
}
