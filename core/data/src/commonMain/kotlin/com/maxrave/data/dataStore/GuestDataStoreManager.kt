package com.maxrave.data.dataStore

import com.maxrave.domain.manager.DataStoreManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** Guest-only view: retain existing data on disk, but never use saved account credentials. */
internal class GuestDataStoreManager(private val backing: DataStoreManager) : DataStoreManager by backing {
    override val loggedIn: Flow<String> = flowOf(DataStoreManager.FALSE)
    override val cookie: Flow<String> = flowOf("")
    override val pageId: Flow<String> = flowOf("")
    override val authUser: Flow<Int> = flowOf(0)
    override val dataSyncId: Flow<String> = flowOf("")
    override val spdc: Flow<String> = flowOf("")
    override val spotifyPersonalToken: Flow<String> = flowOf("")
    override val spotifyPersonalTokenExpires: Flow<Long> = flowOf(0L)
    // CommonRepository normally resets the personal-token cache at startup; keep existing
    // account data untouched in guest mode, as well as inaccessible to the player.
    override suspend fun setSpotifyPersonalToken(token: String) = Unit
    override suspend fun setSpotifyPersonalTokenExpires(expires: Long) = Unit
    override val spotifyLyrics: Flow<String> = flowOf(DataStoreManager.FALSE)
    override val spotifyCanvas: Flow<String> = flowOf(DataStoreManager.FALSE)
    override val sendBackToGoogle: Flow<String> = flowOf(DataStoreManager.FALSE)
    override val syncFollowToYouTube: Flow<String> = flowOf(DataStoreManager.FALSE)
    override val discordToken: Flow<String> = flowOf("")
    override val discordSession: Flow<com.maxrave.domain.data.model.discord.DiscordSession?> = flowOf(null)
    override val richPresenceEnabled: Flow<String> = flowOf(DataStoreManager.FALSE)
    override val lastfmSessionKey: Flow<String> = flowOf("")
    override val lastfmUsername: Flow<String> = flowOf("")
    override val lastfmScrobbleEnabled: Flow<String> = flowOf(DataStoreManager.FALSE)
    override val blogNotificationEnabled: Flow<String> = flowOf(DataStoreManager.FALSE)
    override fun getString(key: String): Flow<String?> =
        if (key == "AccountName" || key == "AccountThumbUrl") flowOf(null) else backing.getString(key)
}
