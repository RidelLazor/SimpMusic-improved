package com.maxrave.simpmusic.google

import java.net.HttpURLConnection
import java.net.URI
import java.net.URLDecoder
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeoutException
import org.junit.Assert.*
import org.junit.Test

class GoogleDesktopLoopbackTest {
    private val clientId = "123456789-example.apps.googleusercontent.com"
    private fun param(uri: URI, name: String) = uri.rawQuery.split('&').map { it.split('=', limit = 2) }
        .single { it[0] == name }.let { URLDecoder.decode(it[1], "UTF-8") }
    private fun request(url: String): Pair<Int, String> {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = 2000
        connection.readTimeout = 2000
        val status = connection.responseCode
        val body = (if (status >= 400) connection.errorStream else connection.inputStream).bufferedReader().use { it.readText() }
        assertEquals("no-store", connection.getHeaderField("Cache-Control"))
        connection.disconnect()
        return status to body
    }
    @Test fun acceptsOneValidCallbackAndDoesNotEchoCredentials() {
        val receiver = GoogleDesktopLoopback.open(clientId, "N".repeat(43))
        val auth = receiver.authorizationUri
        val redirect = param(auth, "redirect_uri")
        assertTrue(redirect.startsWith("http://127.0.0.1:"))
        val state = param(auth, "state")
        val invalid = request("$redirect?state=wrong&code=bad")
        assertEquals(400, invalid.first)
        val valid = request("$redirect?state=$state&code=private-auth-code")
        assertEquals(200, valid.first)
        assertFalse(valid.second.contains("private-auth-code"))
        assertFalse(valid.second.contains(state))
        assertEquals("private-auth-code", receiver.await(1).code)
        try { request("$redirect?state=$state&code=again"); fail("listener should be closed") }
        catch (_: java.io.IOException) { }
    }
    @Test fun denialReturnsGenericPageAndStops() {
        val receiver = GoogleDesktopLoopback.open(clientId, "N".repeat(43))
        val auth = receiver.authorizationUri
        val redirect = param(auth, "redirect_uri")
        val state = param(auth, "state")
        val response = request("$redirect?state=$state&error=access_denied")
        assertEquals(200, response.first)
        assertTrue(response.second.contains("canceled"))
        try { receiver.await(1); fail("denial must not produce credentials") }
        catch (e: ExecutionException) { assertTrue(e.cause is AuthorizationDeniedException) }
    }
    @Test fun timeoutClosesListener() {
        val receiver = GoogleDesktopLoopback.open(clientId, "N".repeat(43))
        val redirect = param(receiver.authorizationUri, "redirect_uri")
        try { receiver.await(1); fail("expected timeout") }
        catch (_: TimeoutException) { }
        try { request("$redirect?state=x&code=y"); fail("listener should be closed") }
        catch (_: java.io.IOException) { }
    }
}
