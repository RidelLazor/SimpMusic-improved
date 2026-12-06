package com.maxrave.data.dataStore

import com.maxrave.domain.manager.DataStoreManager
import kotlin.test.Test
import kotlin.test.assertEquals

class LyricsProviderDefaultTest {
    @Test fun betterLyricsIsTheDefaultForAnUnsetPreference() {
        assertEquals(DataStoreManager.BETTER_LYRICS, resolveLyricsProvider(null))
    }
    @Test fun previouslySelectedProvidersArePreserved() {
        for (provider in listOf(DataStoreManager.SIMPMUSIC, DataStoreManager.LRCLIB, DataStoreManager.YOUTUBE, DataStoreManager.LIRIQO)) {
            assertEquals(provider, resolveLyricsProvider(provider))
        }
    }
}
