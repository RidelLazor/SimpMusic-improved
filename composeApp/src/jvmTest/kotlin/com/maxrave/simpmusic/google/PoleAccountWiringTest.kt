package com.maxrave.simpmusic.google

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Component-level wiring only: both servers and the Google UI are simulated. */
class PoleAccountWiringTest {
    @Test fun signInThenExplicitConsentPagesAndSignOut() = runBlocking {
        val nonce = "N".repeat(43); val id = "A".repeat(43); val session = "S".repeat(43)
        var linked = false; var signedOut = false; var playlistReads = 0; var consentRequests = 0
        val gateway = PoleAccountClient(MockEngine { request ->
            when (request.url.encodedPath) {
                "/v1/auth/challenge" -> respond("""{"nonce":"$nonce"}""", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                "/v1/auth/session" -> respond("""{"account_id":"$id","session":"$session"}""", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                "/v1/auth/youtube/check" -> { assertEquals("Bearer $session", request.headers[HttpHeaders.Authorization]); linked = true; respond("", HttpStatusCode.NoContent) }
                "/v1/auth/logout" -> { signedOut = true; respond("", HttpStatusCode.NoContent) }
                else -> error("unexpected request")
            }
        }, "https://account.example")
        val transport = YouTubeHttpTransport(MockEngine { request ->
            assertTrue(linked); assertEquals("Bearer youtube-token", request.headers[HttpHeaders.Authorization]); playlistReads++
            val body = when (request.url.encodedPath) {
                "/youtube/v3/playlists" -> """{"items":[{"id":"list","snippet":{"title":"My list"}}]}"""
                "/youtube/v3/playlistItems" -> """{"items":[{"id":"entry","snippet":{"title":"Track"},"contentDetails":{"videoId":"video"}}]}"""
                else -> error("unexpected YouTube route")
            }
            respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        })
        val platform = object : PoleGooglePlatform {
            override suspend fun identityToken(nonce: String): String { assertEquals("N".repeat(43), nonce); return "identity-token" }
            override suspend fun playlistAccessToken(nonce: String): String { consentRequests++; return "youtube-token" }
            override suspend fun revokeAccess(token: String) = Unit
            override suspend fun clearSignInState() = Unit
        }
        try {
            val coordinator = PoleAccountCoordinator(gateway, YouTubePlaylistReader(transport))
            val actions = PoleAccountActions(coordinator, platform)
            val pages = PolePlaylistController(coordinator)
            assertTrue(actions.signIn()); assertEquals(0, consentRequests); assertEquals(0, playlistReads)
            assertTrue(actions.connectPlaylists()); assertEquals(1, consentRequests)
            pages.open(); assertEquals("list", (pages.view.value as PolePlaylistView.Playlists).items.single().id)
            pages.select("list"); assertEquals("Track", (pages.view.value as PolePlaylistView.Items).items.single().title)
            pages.clear(); assertNull(pages.view.value)
            assertTrue(actions.signOut().serverRevoked); assertTrue(signedOut)
            try { coordinator.playlists(); fail("read after sign-out") } catch (_: PoleAccountException) { }
        } finally { gateway.close(); transport.close() }
    }
    @Test fun failedIdentityBindingNeverContactsYouTube() = runBlocking {
        val nonce = "N".repeat(43); val id = "A".repeat(43); val session = "S".repeat(43)
        val gateway = PoleAccountClient(MockEngine { request ->
            when (request.url.encodedPath) {
                "/v1/auth/challenge" -> respond("""{"nonce":"$nonce"}""", HttpStatusCode.OK)
                "/v1/auth/session" -> respond("""{"account_id":"$id","session":"$session"}""", HttpStatusCode.OK)
                "/v1/auth/youtube/check" -> respond("", HttpStatusCode.Forbidden)
                else -> error("unexpected request")
            }
        }, "https://account.example")
        var reads = 0
        val reader = YouTubePlaylistReader { _, _, _ -> reads++; YouTubeReadResponse(200, "{}") }
        try {
            val coordinator = PoleAccountCoordinator(gateway, reader)
            assertTrue(coordinator.signIn { "id-token" })
            assertFalse(coordinator.connectPlaylists { "other-account-token" })
            try { coordinator.playlists(); fail("unbound token accepted") } catch (_: PoleAccountException) { }
            assertEquals(0, reads)
        } finally { gateway.close() }
    }
}
