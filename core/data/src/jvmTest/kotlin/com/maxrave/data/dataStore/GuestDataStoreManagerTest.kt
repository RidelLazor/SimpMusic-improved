package com.maxrave.data.dataStore

import com.maxrave.domain.manager.DataStoreManager
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GuestDataStoreManagerTest {
    @Test
    fun savedAccountsAreIgnoredButOtherSettingsStillWork() = runBlocking {
        val backing = Proxy.newProxyInstance(
            DataStoreManager::class.java.classLoader,
            arrayOf(DataStoreManager::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "getLocation" -> flowOf("ID")
                "getString" -> flowOf("stored")
                else -> error("Guest mode must not read saved account property ${method.name}")
            }
        } as DataStoreManager
        val guest = GuestDataStoreManager(backing)
        assertEquals(DataStoreManager.FALSE, guest.loggedIn.first())
        assertEquals("", guest.cookie.first())
        assertEquals("", guest.spdc.first())
        assertEquals("", guest.spotifyPersonalToken.first())
        assertEquals("", guest.discordToken.first())
        assertNull(guest.discordSession.first())
        assertEquals("", guest.lastfmSessionKey.first())
        assertEquals(DataStoreManager.FALSE, guest.sendBackToGoogle.first())
        assertEquals(DataStoreManager.FALSE, guest.lastfmScrobbleEnabled.first())
        assertNull(guest.getString("AccountName").first())
        assertEquals("ID", guest.location.first())
        assertEquals("stored", guest.getString("UnrelatedSetting").first())
    }
}
