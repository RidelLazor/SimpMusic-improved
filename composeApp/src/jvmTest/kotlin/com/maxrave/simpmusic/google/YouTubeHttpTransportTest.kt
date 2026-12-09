package com.maxrave.simpmusic.google

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class YouTubeHttpTransportTest {
    @Test fun sendsBearerOnlyToFixedGoogleEndpoint() = runBlocking {
        val engine = MockEngine { request ->
            assertEquals(HttpMethod.Get, request.method)
            assertEquals("https", request.url.protocol.name)
            assertEquals("www.googleapis.com", request.url.host)
            assertEquals("/youtube/v3/playlists", request.url.encodedPath)
            assertEquals("Bearer private-token", request.headers[HttpHeaders.Authorization])
            assertEquals("true", request.url.parameters["mine"])
            assertFalse(request.url.toString().contains("private-token"))
            respond("""{"items":[]}""", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val transport = YouTubeHttpTransport(engine)
        try { assertTrue(YouTubePlaylistReader(transport).playlists(BoundYouTubeAccess.fromVerified("test-account", "private-token")).items.isEmpty()) }
        finally { transport.close() }
    }
    @Test fun oversizedSuccessResponseIsRejected() = runBlocking {
        val transport = YouTubeHttpTransport(MockEngine { respond("x".repeat(2_000_001), HttpStatusCode.OK) })
        try {
            try { transport.get(YouTubeResource.PLAYLISTS, emptyMap(), "private-token"); fail("oversize accepted") }
            catch (_: YouTubeReadException) { }
        } finally { transport.close() }
    }
    @Test fun redirectIsNotFollowedOrExposedAsSuccess() = runBlocking {
        var calls = 0
        val engine = MockEngine { _ ->
            calls++
            respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://not-google.example/"))
        }
        val transport = YouTubeHttpTransport(engine)
        try {
            try { YouTubePlaylistReader(transport).playlists(BoundYouTubeAccess.fromVerified("test-account", "private-token")); fail("redirect must not succeed") }
            catch (_: YouTubeReadException) { assertEquals(1, calls) }
        } finally { transport.close() }
    }
}
