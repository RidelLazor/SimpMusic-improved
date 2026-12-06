package com.maxrave.data.dataStore

import com.maxrave.domain.manager.DataStoreManager

/** A user's explicitly selected provider always wins over the app's default. */
internal fun resolveLyricsProvider(saved: String?): String = saved ?: DataStoreManager.BETTER_LYRICS
