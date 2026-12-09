package org.simpmusic.lyrics.parser

import com.maxrave.domain.data.model.metadata.Line
import com.maxrave.domain.data.model.metadata.Lyrics
import com.maxrave.domain.utils.trackMatchScore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.abs

private const val MAX_REFERENCE_SIZE = 1_000_000
private const val MAX_REFERENCE_LINES = 5000
private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

// Search similarity alone is too permissive for a repair reference: two different artists
// sharing one word (e.g. "Example Artist" and "Wrong Artist") can pass its 0.5 name cutoff.
// Compare complete normalized credited names, accepting common multi-artist separators.
private fun referenceArtists(value: String): Set<String> =
    value.split(Regex("\\s*(?:,|;|&|\\bfeat\\.?\\b|\\bft\\.?\\b)\\s*", RegexOption.IGNORE_CASE))
        .map { name -> name.lowercase().filter(Char::isLetterOrDigit) }
        .filter { it.isNotEmpty() }
        .toSet()

/** Lyrica's line reference, after validating the returned song metadata. */
internal fun parseLyricaReference(payload: String, title: String, artist: String, durationSeconds: Int?): Lyrics? {
    if (payload.length > MAX_REFERENCE_SIZE || title.isBlank() || artist.isBlank()) return null
    return runCatching {
        val root = Json.parseToJsonElement(payload) as? JsonObject ?: return@runCatching null
        if (root.string("status") != "success") return@runCatching null
        val data = root["data"] as? JsonObject ?: return@runCatching null
        val candidateTitle = data.string("title")?.takeIf { it.isNotBlank() } ?: return@runCatching null
        val candidateArtist = data.string("artist")?.takeIf { it.isNotBlank() } ?: return@runCatching null
        if (trackMatchScore(title, listOf(artist), candidateTitle, listOf(candidateArtist)) < 1f ||
            referenceArtists(artist).intersect(referenceArtists(candidateArtist)).isEmpty()
        ) return@runCatching null
        val receivedDuration = (data["duration"] as? JsonPrimitive)?.doubleOrNull
        if (durationSeconds != null && durationSeconds > 0 && receivedDuration != null && receivedDuration > 0 &&
            abs(receivedDuration - durationSeconds) > 20.0) return@runCatching null
        val timed = data["timed_lyrics"] as? JsonArray ?: return@runCatching null
        if (timed.size > MAX_REFERENCE_LINES) return@runCatching null
        val lines = timed.mapNotNull { entry ->
            val line = entry as? JsonObject ?: return@mapNotNull null
            val text = line.string("text")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val start = line.string("start_time")?.toLongOrNull()?.takeIf { it >= 0 } ?: return@mapNotNull null
            val end = line.string("end_time")?.toLongOrNull()?.takeIf { it >= 0 } ?: 0L
            Line(end.toString(), start.toString(), emptyList(), text)
        }
        if (lines.isEmpty()) null else Lyrics(lines = lines, syncType = "LINE_SYNCED")
    }.getOrNull()
}

/**
 * CheckLeaked track-lyrics JSON. Caller must independently validate the Spotify track ID before
 * using this transcription; this endpoint does not return track-identifying metadata.
 */
internal fun parseCheckLeakedTrackReference(payload: String): Lyrics? {
    if (payload.length > MAX_REFERENCE_SIZE) return null
    return runCatching {
        val root = Json.parseToJsonElement(payload) as? JsonObject ?: return@runCatching null
        if (root.string("error") != "false" || root.string("syncType") != "LINE_SYNCED") return@runCatching null
        val raw = root["lines"] as? JsonArray ?: return@runCatching null
        if (raw.size > MAX_REFERENCE_LINES) return@runCatching null
        val lines = raw.mapNotNull { entry ->
            val item = entry as? JsonObject ?: return@mapNotNull null
            val text = item.string("words")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val start = item.string("startTimeMs")?.toLongOrNull()?.takeIf { it >= 0 } ?: return@mapNotNull null
            val end = item.string("endTimeMs")?.toLongOrNull()?.takeIf { it >= 0 } ?: 0L
            Line(end.toString(), start.toString(), emptyList(), text)
        }
        if (lines.isEmpty()) null else Lyrics(lines = lines, syncType = "LINE_SYNCED")
    }.getOrNull()
}
