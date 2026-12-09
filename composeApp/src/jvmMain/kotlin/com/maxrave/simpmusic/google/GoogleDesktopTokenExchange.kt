package com.maxrave.simpmusic.google

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.Flow
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Exchanges a desktop PKCE authorization code at Google's fixed HTTPS endpoint.
 * Returned tokens are UNVERIFIED and must not be used to identify a PoleMusic account
 * before a server validates signature, issuer, audience, expiry and the saved nonce.
 * Never log a code, verifier, token, form body or raw response. Run off the UI thread.
 */
internal class GoogleDesktopTokenExchange(
    private val clientId: String,
    private val clientSecret: String? = null,
    private val transport: (String) -> ExchangeResponse = ::postToGoogle,
) {
    fun exchange(code: AuthorizationCode): UnverifiedGoogleTokens {
        require(clientId.matches(Regex("[A-Za-z0-9_-]+\\.apps\\.googleusercontent\\.com")))
        require(clientSecret == null || clientSecret.matches(Regex("[A-Za-z0-9._~-]{1,256}")))
        val fields = mutableListOf(
            "client_id" to clientId,
            "code" to code.code,
            "code_verifier" to code.verifier,
            "grant_type" to "authorization_code",
            "redirect_uri" to code.redirectUri.toString(),
        )
        // Desktop apps are public clients: a locally supplied client secret is identification,
        // never a substitute for PKCE or a confidential credential embedded in a release.
        clientSecret?.let { fields.add("client_secret" to it) }
        val form = fields.joinToString("&") { (k, v) -> "${encode(k)}=${encode(v)}" }
        val response = try {
            transport(form)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw GoogleTokenExchangeException()
        } catch (_: Exception) {
            throw GoogleTokenExchangeException()
        }
        if (response.status !in 200..299 || response.body.length > 32768) throw GoogleTokenExchangeException()
        return try {
            val obj = Json.parseToJsonElement(response.body).jsonObject
            val id = obj.getValue("id_token").jsonPrimitive
            val access = obj.getValue("access_token").jsonPrimitive
            require(id.isString && access.isString)
            val idToken = id.content
            val accessToken = access.content
            val tokenType = obj.getValue("token_type").jsonPrimitive.content
            require(tokenType.equals("Bearer", ignoreCase = true))
            val scopeString = obj["scope"]?.jsonPrimitive?.content ?: ""
            require(scopeString.length <= 4096)
            val grantedScopes = scopeString.split(' ').filter { it.isNotBlank() }.toSet()
            val expires = obj.getValue("expires_in").jsonPrimitive.longOrNull ?: throw IllegalArgumentException()
            require(idToken.isNotBlank() && idToken.length <= 16384)
            require(accessToken.isNotBlank() && accessToken.length <= 8192)
            require(expires in 1..86400)
            UnverifiedGoogleTokens(idToken, accessToken, expires, code.nonce, grantedScopes)
        } catch (_: Exception) {
            throw GoogleTokenExchangeException()
        }
    }
    companion object {
        private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER).build()
        private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")
        private fun postToGoogle(form: String): ExchangeResponse {
            val request = HttpRequest.newBuilder(URI("https://oauth2.googleapis.com/token"))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build()
            val response = client.send(request) { LimitedExchangeBody(32_768) }
            return ExchangeResponse(response.statusCode(), response.body().decodeToString(throwOnInvalidSequence = true))
        }
    }
}

/** JVM HTTP subscriber applies a byte limit before buffering, not after. */
internal class LimitedExchangeBody(private val limit: Int) : HttpResponse.BodySubscriber<ByteArray> {
    private val output = ByteArrayOutputStream()
    private val future = CompletableFuture<ByteArray>()
    private var subscription: Flow.Subscription? = null
    override fun getBody(): CompletionStage<ByteArray> = future
    override fun onSubscribe(value: Flow.Subscription) {
        if (subscription != null) { value.cancel(); return }
        subscription = value
        value.request(1)
    }
    override fun onNext(items: MutableList<ByteBuffer>) {
        if (future.isDone) return
        val remaining = items.sumOf { it.remaining().toLong() }
        if (remaining > limit.toLong() - output.size()) {
            subscription?.cancel()
            future.completeExceptionally(GoogleTokenExchangeException())
            return
        }
        items.forEach { buffer -> val bytes = ByteArray(buffer.remaining()); buffer.get(bytes); output.write(bytes) }
        subscription?.request(1)
    }
    override fun onError(error: Throwable) { future.completeExceptionally(GoogleTokenExchangeException()) }
    override fun onComplete() { future.complete(output.toByteArray()) }
}

internal class ExchangeResponse(val status: Int, val body: String)
/** Deliberately not a data class; toString never serializes secrets. */
internal class UnverifiedGoogleTokens(
    val idToken: String,
    val accessToken: String,
    val expiresIn: Long,
    val expectedNonce: String,
    val grantedScopes: Set<String>,
)
internal class GoogleTokenExchangeException : Exception("Google token exchange failed")
