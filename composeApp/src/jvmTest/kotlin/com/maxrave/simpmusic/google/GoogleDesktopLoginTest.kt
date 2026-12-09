package com.maxrave.simpmusic.google

import java.net.URI
import java.net.URLDecoder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class GoogleDesktopLoginTest {
    private val id = "123456789-example.apps.googleusercontent.com"
    private val nonce = "N".repeat(43)
    private fun param(uri: URI, name: String) = uri.rawQuery.split('&').map { it.split('=', limit = 2) }
        .single { it[0] == name }.let { URLDecoder.decode(it[1], "UTF-8") }
    private fun fakeBrowser(auth: URI) {
        val callback = param(auth, "redirect_uri") + "?state=" + param(auth, "state") + "&code=test-code"
        URI(callback).toURL().openConnection().getInputStream().use { it.readBytes() }
    }
    private fun fakeExchange(code: AuthorizationCode): UnverifiedGoogleTokens {
        assertEquals("test-code", code.code); assertEquals(nonce, code.nonce)
        return UnverifiedGoogleTokens("unverified-id", "unbound-access", 3600, code.nonce, setOf("openid", "https://www.googleapis.com/auth/youtube.readonly"))
    }
    @Test fun separateIdentityAndPlaylistAuthorizationUseBrowserAndLoopback() = runBlocking {
        val scopes = mutableListOf<String>()
        val login = GoogleDesktopLogin(id, { uri -> scopes += param(uri, "scope"); fakeBrowser(uri) }, ::fakeExchange, 5)
        assertEquals("unverified-id", login.identityToken(nonce))
        assertEquals("unbound-access", login.playlistAccessToken(nonce))
        assertFalse(scopes[0].contains("youtube.readonly")); assertTrue(scopes[1].contains("youtube.readonly"))
    }
    @Test fun deniedPlaylistScopeNeverReturnsAccessToken() = runBlocking {
        val login = GoogleDesktopLogin(id, ::fakeBrowser, { code ->
            UnverifiedGoogleTokens("id", "private-access", 3600, code.nonce, setOf("openid"))
        }, 5)
        try { login.playlistAccessToken(nonce); fail("missing playlist scope accepted") }
        catch (_: IllegalStateException) { }
    }
    @Test fun cancelClosesLoopbackListener() = runBlocking {
        val started = CountDownLatch(1); val block = CountDownLatch(1); val redirect = AtomicReference<String>()
        val login = GoogleDesktopLogin(id, { uri -> redirect.set(param(uri, "redirect_uri")); started.countDown(); block.await() }, ::fakeExchange, 5)
        val pending = async(start = CoroutineStart.UNDISPATCHED) { login.identityToken(nonce) }
        assertTrue(started.await(5, TimeUnit.SECONDS)); pending.cancelAndJoin()
        try { URI(redirect.get()).toURL().openConnection().getInputStream(); fail("listener still open") }
        catch (_: java.io.IOException) { }
    }
}
