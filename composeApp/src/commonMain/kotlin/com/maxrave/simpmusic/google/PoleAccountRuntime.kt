package com.maxrave.simpmusic.google

import androidx.compose.runtime.Composable
import io.ktor.client.engine.cio.CIO

/**
 * Security gate: empty means the service is not configured and account UI cannot be used.
 * A release build may set this ONLY to its reviewed, owned HTTPS account-service origin.
 * Never derive it from a deep link, account profile, remote API response, or arbitrary input.
 */
internal object PoleAccountConfiguration {
    const val SERVICE_ORIGIN: String = "https://accounts.polemusic.cc.cd"
}

/** Application-process state, intentionally memory only; no Activity is retained here. */
internal class PoleAccountRuntime private constructor(origin: String) {
    private val gateway = PoleAccountClient(CIO.create(), origin)
    private val transport = YouTubeHttpTransport(CIO.create())
    val revoker = GoogleTokenRevoker(CIO.create())
    val coordinator = PoleAccountCoordinator(gateway, YouTubePlaylistReader(transport))

    companion object {
        // The default build is deliberately disabled. No network clients exist in that case.
        val configured: PoleAccountRuntime? by lazy {
            PoleAccountConfiguration.SERVICE_ORIGIN.takeIf { it.isNotBlank() }?.let(::PoleAccountRuntime)
        }
    }
}

/** Remembered only while Settings owns its UI; implementations must not retain an Activity. */
@Composable
internal expect fun rememberPoleGooglePlatform(revoker: GoogleTokenRevoker): PoleGooglePlatform?
