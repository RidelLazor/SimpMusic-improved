package com.maxrave.simpmusic.google

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * An unintegrated desktop OAuth attempt. The caller must first bind an HTTP listener on
 * 127.0.0.1 at [port], open [authorizationUri] in the system browser, and handle the response.
 * No credentials are persisted or logged here. This is not an account/session implementation:
 * the code must still be exchanged, and the ID token independently verified on a backend.
 */
internal enum class GoogleDesktopPurpose {
    SIGN_IN,
    /** Only use after a user explicitly chooses to connect their YouTube playlists. */
    CONNECT_PLAYLISTS,
}

internal class GoogleDesktopAuthorization private constructor(
    private val clientId: String,
    val port: Int,
    private val verifier: String,
    private val state: String,
    val nonce: String,
    private val purpose: GoogleDesktopPurpose,
) {
    private var finished = false
    val redirectUri: URI = URI("http://127.0.0.1:$port/oauth/google/callback")
    val authorizationUri: URI = URI(
        "https://accounts.google.com/o/oauth2/v2/auth?" +
            listOf(
                "client_id" to clientId,
                "redirect_uri" to redirectUri.toString(),
                "response_type" to "code",
                "scope" to if (purpose == GoogleDesktopPurpose.CONNECT_PLAYLISTS) {
                    "openid email profile https://www.googleapis.com/auth/youtube.readonly"
                } else {
                    "openid email profile"
                },
                "state" to state,
                "nonce" to nonce,
                "code_challenge" to challenge(verifier),
                "code_challenge_method" to "S256",
            ).joinToString("&") { (key, value) -> "${encode(key)}=${encode(value)}" },
    )

    /** Returns a code/verifier pair only for a matching, single-use callback. */
    @Synchronized
    fun acceptCallback(callback: URI): AuthorizationCode {
        check(!finished) { "Authorization attempt has already finished" }
        require(
            callback.scheme == "http" && callback.host == "127.0.0.1" &&
                callback.port == port && callback.rawPath == redirectUri.rawPath &&
                callback.rawUserInfo == null && callback.rawFragment == null,
        ) { "Invalid callback address" }
        val params = parseQuery(callback.rawQuery ?: throw IllegalArgumentException("Missing callback parameters"))
        require(params["state"] == state) { "Invalid authorization state" }
        if (params.containsKey("error")) {
            require(!params.containsKey("code")) { "Ambiguous authorization response" }
            finished = true
            throw AuthorizationDeniedException()
        }
        val code = params["code"]
        require(!code.isNullOrBlank() && code.length <= 4096) { "Missing authorization code" }
        finished = true
        return AuthorizationCode(code, verifier, redirectUri, nonce)
    }

    companion object {
        private val rng = SecureRandom()
        /** Nonce must come from the account server's fresh, one-use challenge. */
        fun create(clientId: String, port: Int, nonce: String, purpose: GoogleDesktopPurpose = GoogleDesktopPurpose.SIGN_IN): GoogleDesktopAuthorization {
            require(clientId.matches(Regex("[A-Za-z0-9_-]+\\.apps\\.googleusercontent\\.com")))
            require(port in 1024..65535)
            require(nonce.matches(Regex("[A-Za-z0-9_-]{43}")))
            return GoogleDesktopAuthorization(clientId, port, random(), random(), nonce, purpose)
        }

        internal fun challenge(verifier: String): String =
            Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)),
            )

        private fun random(): String = ByteArray(32).also(rng::nextBytes).let {
            Base64.getUrlEncoder().withoutPadding().encodeToString(it)
        }
        private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
        private fun parseQuery(query: String): Map<String, String> {
            require(query.length <= 8192) { "Callback query too large" }
            val result = mutableMapOf<String, String>()
            for (part in query.split('&')) {
                val pair = part.split('=', limit = 2)
                val key = URLDecoder.decode(pair[0], "UTF-8")
                val value = URLDecoder.decode(pair.getOrElse(1) { "" }, "UTF-8")
                require(key.isNotEmpty() && !result.containsKey(key)) { "Duplicate or empty parameter" }
                result[key] = value
            }
            return result
        }
    }
}

/** Deliberately not a data class: default toString must never include the code or verifier. */
internal class AuthorizationCode(
    val code: String,
    val verifier: String,
    val redirectUri: URI,
    val nonce: String,
)

internal class AuthorizationDeniedException : Exception("User declined authorization")
