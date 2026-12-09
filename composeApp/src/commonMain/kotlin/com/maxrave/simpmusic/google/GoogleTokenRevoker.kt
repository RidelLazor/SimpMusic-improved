package com.maxrave.simpmusic.google

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.request.forms.FormDataContent
import io.ktor.http.parametersOf
import kotlinx.coroutines.CancellationException

/** Revokes Google authorization on explicit user request. Google may revoke all scopes in a
 * combined grant. The token goes only to Google's fixed HTTPS endpoint in a POST body. */
internal class GoogleTokenRevoker(engine: HttpClientEngine) {
    private val client = HttpClient(engine) {
        followRedirects = false
        expectSuccess = false
        install(HttpTimeout) { connectTimeoutMillis = 10_000; requestTimeoutMillis = 15_000; socketTimeoutMillis = 15_000 }
    }
    suspend fun revoke(token: String) {
        require(token.isNotBlank() && token.length <= 8192 && token.none { it.isWhitespace() })
        try {
            client.preparePost("https://oauth2.googleapis.com/revoke") { setBody(FormDataContent(parametersOf("token", token))) }
                .execute { response -> if (response.status.value != 200) throw PoleAccountException() }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { throw PoleAccountException() }
    }
    fun close() = client.close()
}
