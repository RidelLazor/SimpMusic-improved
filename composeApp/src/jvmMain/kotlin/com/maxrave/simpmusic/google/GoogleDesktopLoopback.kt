package com.maxrave.simpmusic.google

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * An isolated loopback receiver for one Windows/desktop authorization attempt. Start it before
 * opening [authorizationUri] in the system browser; call [await] on a background thread.
 * Callers must still exchange the returned code with PKCE and validate the ID token server-side.
 */
internal class GoogleDesktopLoopback private constructor(
    private val server: HttpServer,
    private val attempt: GoogleDesktopAuthorization,
) : AutoCloseable {
    private val outcome = CompletableFuture<AuthorizationCode>()
    private var closed = false
    val authorizationUri: URI get() = attempt.authorizationUri

    private fun handle(exchange: HttpExchange) {
        var result: AuthorizationCode? = null
        var denied: AuthorizationDeniedException? = null
        var status = 400
        var message = "The sign-in response could not be accepted. You can return to PoleMusic."
        try {
            if (exchange.requestMethod == "GET") {
                val relative = exchange.requestURI.toString()
                if (relative.length <= 8192 && relative.startsWith("/")) {
                    try {
                        result = attempt.acceptCallback(URI("http://127.0.0.1:${attempt.port}$relative"))
                        status = 200
                        message = "Sign-in received. You can close this tab and return to PoleMusic."
                    } catch (e: AuthorizationDeniedException) {
                        denied = e
                        status = 200
                        message = "Sign-in was canceled. You can close this tab and return to PoleMusic."
                    } catch (_: IllegalArgumentException) {
                        // Invalid requests are ignored and do not terminate the pending attempt.
                    } catch (_: IllegalStateException) {
                        // A completed attempt cannot be used twice.
                    }
                }
            } else {
                status = 405
            }
            send(exchange, status, message)
        } finally {
            exchange.close()
            // Completion only after the browser receives the response, so await() can stop safely.
            result?.let { outcome.complete(it) }
            denied?.let { outcome.completeExceptionally(it) }
        }
    }

    /** Waits for a single validated callback or times out. Always closes the listener. */
    fun await(timeoutSeconds: Long = 180): AuthorizationCode {
        require(timeoutSeconds in 1..600)
        try {
            return outcome.get(timeoutSeconds, TimeUnit.SECONDS)
        } catch (e: TimeoutException) {
            throw TimeoutException("Google sign-in timed out")
        } finally {
            close()
        }
    }

    @Synchronized
    override fun close() {
        if (!closed) {
            closed = true
            server.stop(0)
            outcome.cancel(false)
        }
    }

    companion object {
        fun open(clientId: String, nonce: String, purpose: GoogleDesktopPurpose = GoogleDesktopPurpose.SIGN_IN): GoogleDesktopLoopback {
            val server = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
            try {
                val attempt = GoogleDesktopAuthorization.create(clientId, server.address.port, nonce, purpose)
                val receiver = GoogleDesktopLoopback(server, attempt)
                server.createContext("/oauth/google/callback", receiver::handle)
                server.start()
                return receiver
            } catch (e: Exception) {
                server.stop(0)
                throw e
            }
        }
        private fun send(exchange: HttpExchange, status: Int, message: String) {
            val bytes = message.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.set("Content-Type", "text/plain; charset=utf-8")
            exchange.responseHeaders.set("Cache-Control", "no-store")
            exchange.responseHeaders.set("X-Content-Type-Options", "nosniff")
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
    }
}
