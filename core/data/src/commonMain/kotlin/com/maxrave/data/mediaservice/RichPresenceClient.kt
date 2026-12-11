package com.maxrave.data.mediaservice

import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.repository.DiscordRepository
import com.my.kizzy.DiscordRPC
import org.simpmusic.discord.DiscordRpc

/**
 * The Rich Presence connection a playback handler holds. A Full build talks to Discord through
 * [DiscordRpc] with an OAuth token; a FOSS build keeps kizzy's [DiscordRPC] and the user's token.
 */
internal interface RichPresenceClient {
    suspend fun updateSong(
        progressMs: Long,
        durationMs: Long,
        speed: Float,
        song: SongEntity,
    ): Result<Unit>

    fun isRpcRunning(): Boolean

    fun closeRPC()
}

/** Desktop: use local Discord IPC when available. Other platforms: null. */
internal expect fun tryCreateLocalDesktopRichPresenceClient(clientId: String): RichPresenceClient?

/** Null when there is no token to connect with. */
internal suspend fun createRichPresenceClient(discordRepository: DiscordRepository): RichPresenceClient? {
    if (discordRepository.isOAuth) {
        tryCreateLocalDesktopRichPresenceClient(OAUTH_FALLBACK_APP_ID)?.let { return it }
        val rpc = DiscordRpc { forceRefresh -> discordRepository.accessToken(forceRefresh) }
        return object : RichPresenceClient {
            override suspend fun updateSong(
                progressMs: Long,
                durationMs: Long,
                speed: Float,
                song: SongEntity,
            ) = rpc.updateSong(progressMs, durationMs, speed, song)

            override fun isRpcRunning() = rpc.isRpcRunning()

            override fun closeRPC() = rpc.closeRPC()
        }
    }
    tryCreateLocalDesktopRichPresenceClient(KIZZY_APPLICATION_ID)?.let { return it }
    val token = discordRepository.accessToken() ?: return null
    val rpc = DiscordRPC(token)
    return object : RichPresenceClient {
        override suspend fun updateSong(
            progressMs: Long,
            durationMs: Long,
            speed: Float,
            song: SongEntity,
        ) = rpc.updateSong(progressMs, durationMs, speed, song)

        override fun isRpcRunning() = rpc.isRpcRunning()

        override fun closeRPC() = rpc.closeRPC()
    }
}

// SimpMusic Discord application IDs used by existing Rich Presence implementations.
private const val KIZZY_APPLICATION_ID = "1271273225120125040"
// Full/OAuth builds configure the real ID at runtime; this fallback is used only for local IPC
// discovery when the OAuth app id isn't directly accessible from this module.
private const val OAUTH_FALLBACK_APP_ID = "1271273225120125040"
