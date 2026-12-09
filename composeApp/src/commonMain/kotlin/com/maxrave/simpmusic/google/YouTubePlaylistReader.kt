package com.maxrave.simpmusic.google

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Only these fixed YouTube Data API routes may be called by an implementing transport. */
internal enum class YouTubeResource(val path: String) {
    PLAYLISTS("/youtube/v3/playlists"),
    PLAYLIST_ITEMS("/youtube/v3/playlistItems"),
}

/** Implementations must use https://www.googleapis.com, Authorization: Bearer, no redirects,
 * timeouts, and must never log credentials or private playlist contents. Not implemented yet. */
internal fun interface YouTubeReadTransport {
    suspend fun get(resource: YouTubeResource, parameters: Map<String, String>, bearer: String): YouTubeReadResponse
}
internal class YouTubeReadResponse(val status: Int, val body: String)
internal class YouTubeReadException : Exception("Unable to read YouTube playlists")
/** A 401 means this access token is unusable; it does not prove the Google grant was revoked. */
internal class YouTubeAuthorizationException : Exception("YouTube authorization needs renewal")
internal class YouTubePage<T>(val items: List<T>, val nextPageToken: String?)
internal class YouTubePlaylist(val id: String, val title: String, val itemCount: Int?)
/** videoId may be absent if YouTube reports an unavailable/deleted item. */
internal class YouTubePlaylistItem(val id: String, val title: String, val videoId: String?)

/**
 * Read-only API data parser, one page per call. Does not authenticate, persist data, render a
 * player or automatically import into the existing unofficial playback system. The caller must
 * obtain explicit user consent for youtube.readonly and comply with YouTube API policies.
 */
internal class YouTubePlaylistReader(private val transport: YouTubeReadTransport) {
    suspend fun playlists(access: BoundYouTubeAccess, pageToken: String? = null): YouTubePage<YouTubePlaylist> {
        val p = parameters(pageToken).apply { put("part", "snippet,contentDetails"); put("mine", "true") }
        val root = fetch(YouTubeResource.PLAYLISTS, p, access.token)
        val items = root.array("items").mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj.string("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val title = obj.obj("snippet")?.string("title") ?: return@mapNotNull null
            val count = obj.obj("contentDetails")?.get("itemCount")?.let { (it as? JsonPrimitive)?.intOrNull }
            YouTubePlaylist(id, title, count)
        }
        return YouTubePage(items, root.string("nextPageToken"))
    }

    suspend fun playlistItems(access: BoundYouTubeAccess, playlistId: String, pageToken: String? = null): YouTubePage<YouTubePlaylistItem> {
        require(playlistId.isNotBlank() && playlistId.length <= 256)
        val p = parameters(pageToken).apply { put("part", "snippet,contentDetails"); put("playlistId", playlistId) }
        val root = fetch(YouTubeResource.PLAYLIST_ITEMS, p, access.token)
        val items = root.array("items").mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj.string("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val title = obj.obj("snippet")?.string("title") ?: return@mapNotNull null
            val videoId = obj.obj("contentDetails")?.string("videoId")?.takeIf { it.isNotBlank() }
            YouTubePlaylistItem(id, title, videoId)
        }
        return YouTubePage(items, root.string("nextPageToken"))
    }

    private fun parameters(pageToken: String?): MutableMap<String, String> = mutableMapOf("maxResults" to "50").apply {
        if (pageToken != null) { require(pageToken.isNotBlank() && pageToken.length <= 1024); put("pageToken", pageToken) }
    }
    private suspend fun fetch(resource: YouTubeResource, parameters: Map<String, String>, token: String): JsonObject {
        require(token.isNotBlank() && token.length <= 8192 && token.none { it.isWhitespace() })
        val response = transport.get(resource, parameters, token)
        if (response.status == 401) throw YouTubeAuthorizationException()
        if (response.status !in 200..299 || response.body.length > 2_000_000) throw YouTubeReadException()
        return try { Json.parseToJsonElement(response.body).jsonObject } catch (_: Exception) { throw YouTubeReadException() }
    }
    private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    private fun JsonObject.obj(key: String): JsonObject? = get(key) as? JsonObject
    private fun JsonObject.array(key: String): List<JsonElement> = (get(key) as? JsonArray)?.toList() ?: emptyList()
}
