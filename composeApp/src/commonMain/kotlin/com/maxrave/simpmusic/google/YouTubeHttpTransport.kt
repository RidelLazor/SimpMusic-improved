package com.maxrave.simpmusic.google

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.prepareGet
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.readBuffer
import kotlinx.io.readByteArray
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CancellationException

/**
 * The only outbound destination is Google's HTTPS Data API. No cookie, key, OAuth credential
 * or playlist body is logged. Redirects are disabled so bearer tokens cannot be forwarded.
 * The engine must not have request/response logging or credential-capturing interceptors.
 * This transport is not connected to UI or any playback functionality.
 */
internal class YouTubeHttpTransport(engine: HttpClientEngine) : YouTubeReadTransport {
    private val client = HttpClient(engine) {
        followRedirects = false
        expectSuccess = false
        install(HttpTimeout) { connectTimeoutMillis = 10_000; requestTimeoutMillis = 15_000; socketTimeoutMillis = 15_000 }
    }

    override suspend fun get(resource: YouTubeResource, parameters: Map<String, String>, bearer: String): YouTubeReadResponse {
        require(bearer.isNotBlank() && bearer.length <= 8192 && bearer.none { it.isWhitespace() })
        val allowed = setOf("part", "mine", "playlistId", "pageToken", "maxResults")
        require(parameters.keys.all { it in allowed })
        return try {
            client.prepareGet("https://www.googleapis.com${resource.path}") {
                header(HttpHeaders.Authorization, "Bearer $bearer")
                header(HttpHeaders.Accept, "application/json")
                parameters.forEach { (key, value) -> parameter(key, value) }
            }.execute { response ->
                val status = response.status.value
                if (status !in 200..299) YouTubeReadResponse(status, "") else {
                    // Streaming is essential: non-streaming Ktor calls cache the whole response
                    // before a body-size check. Read at most one byte over the accepted limit.
                    val bytes = response.bodyAsChannel().readBuffer(2_000_001L).readByteArray()
                    if (bytes.size > 2_000_000) throw YouTubeReadException()
                    YouTubeReadResponse(status, bytes.decodeToString(throwOnInvalidSequence = true))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            throw YouTubeReadException()
        }
    }
    fun close() { client.close() }
}
