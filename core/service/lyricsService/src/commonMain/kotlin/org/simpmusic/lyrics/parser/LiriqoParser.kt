package org.simpmusic.lyrics.parser

import com.maxrave.domain.utils.trackMatchScore
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.simpmusic.lyrics.domain.Lyrics
import kotlin.math.abs

@Serializable
internal data class LiriqoResponse(val videoId: String? = null, val primary: LiriqoTrack? = null, val tracks: List<LiriqoTrack> = emptyList())
@Serializable
internal data class LiriqoTrack(
    val provider: String = "", val upstreamProvider: String? = null, val lyricsSource: String? = null,
    val title: String? = null, val artist: String? = null, val duration: Int? = null,
    val syncLevel: String? = null, val plain: String? = null, val timed: List<LiriqoLine> = emptyList(),
)
@Serializable
internal data class LiriqoLine(
    val text: String = "", val start: Long? = null, val end: Long? = null,
    val words: List<LiriqoWord> = emptyList(), val isBackground: Boolean = false,
)
@Serializable
internal data class LiriqoWord(val text: String = "", val start: Long? = null, val end: Long? = null)

/**
 * Only use sources whose attribution can be preserved. In particular, Unison needs a linked
 * contributor credit; its aggregated response does not reliably include that, so it is excluded.
 * Never infer rich timings or interpolate an unsynchronized line.
 */
internal fun parseLiriqoResponse(json: String, videoId: String, title: String, artist: String, duration: Int): Pair<Lyrics, String>? {
    val response = Json { ignoreUnknownKeys = true; isLenient = true }.decodeFromString<LiriqoResponse>(json)
    if (response.videoId != null && response.videoId != videoId) return null
    val allowed = setOf("netease", "kugou_legato", "qq_portato", "apple_music_liriqo", "musixmatch", "lrclib", "ytm_line", "petitlyrics", "kuwo", "migu")
    val candidates = listOfNotNull(response.primary) + response.tracks
    for (track in candidates) {
        if (track.provider !in allowed) continue
        if (track.title.isNullOrBlank() || track.artist.isNullOrBlank()) continue
        if (trackMatchScore(title, listOf(artist), track.title, listOf(track.artist)) <= 0f) continue
        if (track.duration != null && duration > 0 && abs(track.duration - duration) > 4) continue
        val lyrics = parseLiriqoTrack(track) ?: continue
        val source = track.lyricsSource?.takeIf { it.isNotBlank() } ?: track.upstreamProvider?.takeIf { it.isNotBlank() } ?: when(track.provider) {
            "netease" -> "NetEase Cloud Music"; "kugou_legato" -> "KuGou"; "qq_portato" -> "QQ Music"
            "apple_music_liriqo" -> "Apple Music"; "musixmatch" -> "Musixmatch"; "lrclib" -> "LRCLIB"
            "ytm_line" -> "YouTube Music"; "petitlyrics" -> "PetitLyrics"; "kuwo" -> "Kuwo"; "migu" -> "Migu"
            else -> continue
        }
        return lyrics to source
    }
    return null
}

internal fun parseLiriqoTrack(track: LiriqoTrack): Lyrics? {
    var rich = false
    val lines = track.timed.mapNotNull { line ->
        val start = line.start ?: return@mapNotNull null
        if (start < 0 || line.text.isBlank()) return@mapNotNull null
        val end = line.end?.takeIf { it >= start } ?: start
        val words = timedText(line.text, line.words)
        if (words != null) rich = true
        var text = words ?: line.text
        if (line.isBackground && !(line.text.trim().startsWith('(') && line.text.trim().endsWith(')'))) text = "($text)"
        Lyrics.LyricsX.Line(end.toString(), start.toString(), emptyList(), text)
    }.sortedBy { it.startTimeMs.toLong() }
    if (lines.isNotEmpty()) return Lyrics(Lyrics.LyricsX(lines, if (rich) "RICH_SYNCED" else "LINE_SYNCED"))
    val plain = track.plain?.lines()?.filter { it.isNotBlank() }.orEmpty()
    if (plain.isEmpty()) return null
    return Lyrics(Lyrics.LyricsX(plain.map { Lyrics.LyricsX.Line("0", "0", emptyList(), it) }, "UNSYNCED"))
}

/** Reconstruct spaces from the line text, not guesses between provider word fragments. */
private fun timedText(text: String, words: List<LiriqoWord>): String? {
    if (words.isEmpty()) return null
    val result = StringBuilder(); var pos = 0; var previous = -1L
    for (word in words) {
        val start = word.start ?: return null
        if (start < 0 || start < previous || word.text.isBlank() || (word.end != null && word.end < start)) return null
        val fragment = word.text.trim()
        val index = text.indexOf(fragment, pos)
        if (index < pos || index < 0) return null
        result.append(text.substring(pos, index)).append('<').append(formatLiriqoTime(start)).append('>').append(fragment)
        pos = index + fragment.length; previous = start
    }
    result.append(text.substring(pos))
    return result.toString()
}

private fun formatLiriqoTime(ms: Long): String {
    val minutes = ms / 60000; val seconds = (ms / 1000) % 60; val milli = ms % 1000
    return "${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}.${milli.toString().padStart(3, '0')}"
}
