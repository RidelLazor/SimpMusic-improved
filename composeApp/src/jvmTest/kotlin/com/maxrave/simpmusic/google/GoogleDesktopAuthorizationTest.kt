package com.maxrave.simpmusic.google

import java.net.URI
import java.net.URLDecoder
import org.junit.Assert.*
import org.junit.Test

class GoogleDesktopAuthorizationTest {
    private val clientId = "123456789-example.apps.googleusercontent.com"
    private fun attempt() = GoogleDesktopAuthorization.create(clientId, 49152, "N".repeat(43))
    private fun parameter(uri: URI, name: String): String = uri.rawQuery.split('&')
        .map { it.split('=', limit = 2) }
        .single { it[0] == name }
        .let { URLDecoder.decode(it[1], "UTF-8") }
    private inline fun <reified T : Throwable> fails(action: () -> Unit) {
        try { action(); fail("Expected ${T::class.java.simpleName}") }
        catch (e: Throwable) { if (e !is T) throw e }
    }
    private fun callback(a: GoogleDesktopAuthorization, query: String) = URI("${a.redirectUri}?$query")

    @Test fun rfc7636Challenge() {
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            GoogleDesktopAuthorization.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
        )
    }
    @Test fun browserRequestIsForIdentityOnly() {
        val a = attempt(); val u = a.authorizationUri
        assertEquals("https", u.scheme); assertEquals("accounts.google.com", u.host)
        assertEquals("openid email profile", parameter(u, "scope"))
        assertEquals("S256", parameter(u, "code_challenge_method"))
        assertEquals(a.redirectUri.toString(), parameter(u, "redirect_uri"))
        assertEquals(a.nonce, parameter(u, "nonce"))
        assertNotEquals(parameter(u, "state"), parameter(u, "nonce"))
        assertNotEquals(parameter(u, "state"), parameter(attempt().authorizationUri, "state"))
    }
    @Test fun playlistScopeIsRequestedOnlyForExplicitPlaylistConnection() {
        val a = GoogleDesktopAuthorization.create(clientId, 49152, "N".repeat(43), GoogleDesktopPurpose.CONNECT_PLAYLISTS)
        assertEquals("openid email profile https://www.googleapis.com/auth/youtube.readonly", parameter(a.authorizationUri, "scope"))
        assertFalse(parameter(a.authorizationUri, "scope").contains("youtube.force-ssl"))
    }
    @Test fun matchingCodeIsAcceptedOnlyOnceAndNotPrinted() {
        val a = attempt(); val state = parameter(a.authorizationUri, "state")
        val result = a.acceptCallback(callback(a, "state=$state&code=confidential-code"))
        assertEquals("confidential-code", result.code)
        assertEquals(parameter(a.authorizationUri, "code_challenge"), GoogleDesktopAuthorization.challenge(result.verifier))
        assertEquals(a.nonce, result.nonce)
        assertFalse(result.toString().contains("confidential-code"))
        assertFalse(result.toString().contains(result.verifier))
        fails<IllegalStateException> { a.acceptCallback(callback(a, "state=$state&code=again")) }
    }
    @Test fun wrongStateAndAddressAreRejected() {
        val a = attempt(); val state = parameter(a.authorizationUri, "state")
        fails<IllegalArgumentException> { a.acceptCallback(callback(a, "state=wrong&code=x")) }
        fails<IllegalArgumentException> { a.acceptCallback(URI("http://localhost:49152/oauth/google/callback?state=$state&code=x")) }
        fails<IllegalArgumentException> { a.acceptCallback(URI("http://127.0.0.1:49153/oauth/google/callback?state=$state&code=x")) }
        fails<IllegalArgumentException> { a.acceptCallback(URI("http://127.0.0.1:49152/other?state=$state&code=x")) }
        assertEquals("ok", a.acceptCallback(callback(a, "state=$state&code=ok")).code)
    }
    @Test fun duplicatesAndAmbiguousErrorsAreRejected() {
        val a = attempt(); val state = parameter(a.authorizationUri, "state")
        fails<IllegalArgumentException> { a.acceptCallback(callback(a, "state=$state&state=$state&code=x")) }
        fails<IllegalArgumentException> { a.acceptCallback(callback(a, "state=$state&error=denied&code=x")) }
        fails<IllegalArgumentException> { a.acceptCallback(callback(a, "state=$state&code=")) }
    }
    @Test fun deniedRequiresMatchingStateAndEndsAttempt() {
        val a = attempt(); val state = parameter(a.authorizationUri, "state")
        fails<IllegalArgumentException> { a.acceptCallback(callback(a, "state=wrong&error=access_denied")) }
        fails<AuthorizationDeniedException> { a.acceptCallback(callback(a, "state=$state&error=access_denied")) }
        fails<IllegalStateException> { a.acceptCallback(callback(a, "state=$state&code=x")) }
    }
}
