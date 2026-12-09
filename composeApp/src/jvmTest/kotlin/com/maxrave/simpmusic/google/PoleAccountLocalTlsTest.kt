package com.maxrave.simpmusic.google

import io.ktor.client.engine.cio.CIO
import io.ktor.client.HttpClient
import io.ktor.client.request.preparePost
import io.ktor.client.request.post
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyStore
import java.security.cert.CertificateFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Loopback Go TLS service with FAKE Google identity; never accepts user credentials. */
class PoleAccountLocalTlsTest {
    @Test fun cioClientUsesRealLocalGoServiceWithFakeIdentity() = runBlocking {
        val dir = System.getenv("POLE_ACCOUNT_TEST_HARNESS_DIR")
        assumeTrue("optional local TLS harness is disabled", !dir.isNullOrBlank())
        val base = Path.of(dir!!)
        val origin = Files.readString(base.resolve("url"))
        val uri = URI.create(origin)
        check(uri.scheme == "https" && uri.host == "127.0.0.1" && uri.port > 0)
        val certificate = Files.newInputStream(base.resolve("cert.pem")).use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
        val keys = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null); setCertificateEntry("test-only", certificate) }
        val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(keys) }
        val manager = trust.trustManagers.filterIsInstance<X509TrustManager>().single()

        // Production default trust must not accept the test server's self-signed certificate.
        val untrusted = PoleAccountClient(CIO.create(), origin)
        try {
            try { untrusted.challenge(); fail("untrusted test certificate accepted") }
            catch (_: PoleAccountException) { }
        } finally { untrusted.close() }

        // Only this test engine trusts exactly the throwaway harness certificate.
        val probe = HttpClient(CIO.create { https { trustManager = manager } })
        try {
            probe.preparePost("$origin/v1/auth/challenge").execute { response ->
                assertEquals("CIO harness probe status", 200, response.status.value)
            }
        } finally { probe.close() }
        val engine = CIO.create { https { trustManager = manager } }
        val gateway = PoleAccountClient(engine, origin)
        val control = HttpClient(CIO.create { https { trustManager = manager } })
        val reader = YouTubePlaylistReader { _, _, _ -> YouTubeReadResponse(200, """{"items":[]}""") }
        try {
            assertEquals(204, control.post("$origin/test/arm-redirect").status.value)
            try { gateway.challenge(); fail("redirect accepted") } catch (_: PoleAccountException) { }
            assertEquals("0", control.get("$origin/test/redirect-hits").bodyAsText())
            val coordinator = PoleAccountCoordinator(gateway, reader)
            assertTrue(coordinator.signIn { nonce -> "test-identity:$nonce" })
            assertFalse(coordinator.connectPlaylists { "test-other-account" })
            assertTrue(coordinator.connectPlaylists { "test-youtube-access" })
            assertTrue(coordinator.playlists().items.isEmpty())
            val result = coordinator.deleteAccount { token -> assertEquals("test-youtube-access", token) }
            assertTrue(result.accountDeleted)
            assertEquals(true, result.googleAccessRevoked)
            assertEquals(PoleAccountStatus.SignedOut, coordinator.status.value)
        } finally { gateway.close(); control.close() }
    }
}
