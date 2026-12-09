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

class GoogleTokenRevokerTest {
    @Test fun revocationUsesFixedHttpsAndFormBody() = runBlocking {
        val engine = MockEngine { request ->
            assertEquals(HttpMethod.Post, request.method)
            assertEquals("https://oauth2.googleapis.com/revoke", request.url.toString())
            assertFalse(request.url.toString().contains("private-token"))
            val body = (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
            assertTrue(body.contains("token=private-token"))
            respond("", HttpStatusCode.OK)
        }
        val revoker = GoogleTokenRevoker(engine)
        try { revoker.revoke("private-token") } finally { revoker.close() }
    }
    @Test fun redirectIsNotFollowed() = runBlocking {
        var calls = 0
        val engine = MockEngine { calls++; respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://other.example")) }
        val revoker = GoogleTokenRevoker(engine)
        try {
            try { revoker.revoke("private-token"); fail("redirect accepted") }
            catch (_: PoleAccountException) { assertEquals(1, calls) }
        } finally { revoker.close() }
    }
}
