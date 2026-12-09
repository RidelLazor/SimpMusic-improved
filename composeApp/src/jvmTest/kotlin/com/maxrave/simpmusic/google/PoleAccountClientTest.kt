package com.maxrave.simpmusic.google

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PoleAccountClientTest {
    private val nonce = "N".repeat(43)
    private val sessionToken = "S".repeat(43)
    private val account = "A".repeat(43)
    @Test fun challengeSessionMeAndLogoutUseBodyAndBearerNotUrls() = runBlocking {
        val paths = mutableListOf<String>()
        val engine = MockEngine { request ->
            assertEquals("https", request.url.protocol.name); assertEquals("account.example", request.url.host)
            assertFalse(request.url.toString().contains("id-token")); assertFalse(request.url.toString().contains(sessionToken))
            val path = request.url.encodedPath; paths.add(path)
            val body = when (path) {
                "/v1/auth/challenge" -> { assertEquals(HttpMethod.Post, request.method); """{"nonce":"$nonce"}""" }
                "/v1/auth/session" -> {
                    val text = (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
                    assertTrue(text.contains("id-token")); assertTrue(text.contains(nonce))
                    """{"account_id":"$account","session":"$sessionToken"}"""
                }
                "/v1/account/me" -> { assertEquals("Bearer $sessionToken", request.headers[HttpHeaders.Authorization]); """{"account_id":"$account"}""" }
                "/v1/auth/logout" -> { assertEquals("Bearer $sessionToken", request.headers[HttpHeaders.Authorization]); "" }
                else -> error("unexpected path")
            }
            respond(body, if (path.endsWith("logout")) HttpStatusCode.NoContent else HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val client = PoleAccountClient(engine, "https://account.example/")
        try {
            assertEquals(nonce, client.challenge())
            val session = client.signIn("id-token", nonce)
            assertFalse(session.toString().contains(sessionToken))
            assertEquals(account, client.accountId(session)); client.logout(session)
            assertEquals(4, paths.size)
        } finally { client.close() }
    }
    @Test fun playlistTokenIsBoundOnlyAfterServerVerification() = runBlocking {
        val engine = MockEngine { request ->
            assertEquals(HttpMethod.Post, request.method)
            assertEquals("/v1/auth/youtube/check", request.url.encodedPath)
            assertEquals("Bearer $sessionToken", request.headers[HttpHeaders.Authorization])
            val body = (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
            assertTrue(body.contains("private-google-token"))
            assertFalse(request.url.toString().contains("private-google-token"))
            respond("", HttpStatusCode.NoContent)
        }
        val client = PoleAccountClient(engine, "https://account.example")
        try {
            val bound = client.bindYouTubeAccess(PoleSession(account, sessionToken), "private-google-token")
            assertEquals(account, bound.accountId)
            assertFalse(bound.toString().contains("private-google-token"))
        } finally { client.close() }
        val denied = PoleAccountClient(MockEngine { respond("private-response", HttpStatusCode.Forbidden) }, "https://account.example")
        try {
            try { denied.bindYouTubeAccess(PoleSession(account, sessionToken), "private-google-token"); fail("mismatched account accepted") }
            catch (e: PoleAccountException) { assertFalse(e.toString().contains("private-response")) }
        } finally { denied.close() }
    }
    @Test fun accountDeletionUsesAuthenticatedDeleteRequest() = runBlocking {
        val engine = MockEngine { request ->
            assertEquals(HttpMethod.Delete, request.method)
            assertEquals("/v1/account/me", request.url.encodedPath)
            assertEquals("Bearer $sessionToken", request.headers[HttpHeaders.Authorization])
            respond("", HttpStatusCode.NoContent)
        }
        val client = PoleAccountClient(engine, "https://account.example")
        try { client.deleteAccount(PoleSession(account, sessionToken)) } finally { client.close() }
    }
    @Test fun rejectsInsecureOrAmbiguousOrigins() {
        for (url in listOf("http://account.example", "https://account.example/path", "https://user:password@account.example/", "https://account.example/?x=1")) {
            try { PoleAccountClient(MockEngine { error("unused") }, url); fail("invalid origin accepted") }
            catch (_: IllegalArgumentException) { }
        }
    }
    @Test fun rejectsOversizedAccountResponse() = runBlocking {
        val client = PoleAccountClient(MockEngine { respond("x".repeat(32_769), HttpStatusCode.OK) }, "https://account.example")
        try {
            try { client.challenge(); fail("oversized response accepted") }
            catch (_: PoleAccountException) { }
        } finally { client.close() }
    }
    @Test fun rejectsRedirectAndDoesNotExposeBody() = runBlocking {
        val engine = MockEngine { respond("private-response", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://other.example")) }
        val client = PoleAccountClient(engine, "https://account.example")
        try {
            try { client.challenge(); fail("redirect accepted") }
            catch (e: PoleAccountException) { assertFalse(e.toString().contains("private-response")) }
        } finally { client.close() }
    }
}
