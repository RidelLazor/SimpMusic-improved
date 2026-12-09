package com.maxrave.simpmusic.google

import java.net.URI
import java.net.URLDecoder
import org.junit.Assert.*
import org.junit.Test

class GoogleDesktopTokenExchangeTest {
    private val id = "123456789-example.apps.googleusercontent.com"
    private fun code() = AuthorizationCode("a+code", "verifier-xyz", URI("http://127.0.0.1:49152/oauth/google/callback"), "nonce-1")
    private fun fields(form: String) = form.split('&').associate {
        val (k, v) = it.split('=', limit = 2)
        URLDecoder.decode(k, "UTF-8") to URLDecoder.decode(v, "UTF-8")
    }
    private fun fails(transport: (String) -> ExchangeResponse) {
        try { GoogleDesktopTokenExchange(id, transport = transport).exchange(code()); fail("must fail") }
        catch (e: GoogleTokenExchangeException) {
            assertEquals("Google token exchange failed", e.message)
            assertFalse(e.toString().contains("sensitive-data"))
        }
    }
    @Test fun exchangeUsesPkceAndReturnsExplicitlyUnverifiedTokens() {
        val result = GoogleDesktopTokenExchange(id) { form ->
            val p = fields(form)
            assertEquals(id, p["client_id"])
            assertEquals("a+code", p["code"])
            assertEquals("verifier-xyz", p["code_verifier"])
            assertEquals("authorization_code", p["grant_type"])
            assertEquals("http://127.0.0.1:49152/oauth/google/callback", p["redirect_uri"])
            assertFalse(p.containsKey("client_secret"))
            ExchangeResponse(200, """{"id_token":"private-id-token","access_token":"private-access-token","expires_in":3600,"token_type":"Bearer","scope":"openid"}""")
        }.exchange(code())
        assertEquals("private-id-token", result.idToken)
        assertEquals("private-access-token", result.accessToken)
        assertEquals("nonce-1", result.expectedNonce)
        assertEquals(3600L, result.expiresIn)
        assertFalse(result.toString().contains("private"))
    }
    @Test fun errorsNeverExposeRawResponseOrRequest() {
        fails { ExchangeResponse(400, "sensitive-data") }
        fails { throw IllegalStateException("sensitive-data") }
        fails { ExchangeResponse(200, "sensitive-data") }
        fails { ExchangeResponse(200, """{"id_token":null,"access_token":"a","expires_in":3600,"token_type":"Bearer","scope":"openid"}""") }
        fails { ExchangeResponse(200, """{"id_token":"a","access_token":"b","expires_in":0}""") }
        fails { ExchangeResponse(200, "x".repeat(32769)) }
    }
    @Test fun optionalLocallyConfiguredClientSecretIsSentOnlyInFormWithPkce() {
        GoogleDesktopTokenExchange(id, "synthetic-secret") { form ->
            val p = fields(form)
            assertEquals("synthetic-secret", p["client_secret"])
            assertEquals("verifier-xyz", p["code_verifier"])
            ExchangeResponse(200, """{"id_token":"id","access_token":"access","expires_in":60,"token_type":"Bearer","scope":"openid"}""")
        }.exchange(code())
    }

}
