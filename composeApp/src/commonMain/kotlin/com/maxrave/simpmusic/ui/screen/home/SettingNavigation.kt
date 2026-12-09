package com.maxrave.simpmusic.ui.screen.home

/** Must match the order of the LazyColumn's keyed items, including platform-only sections. */
internal fun settingSectionKeys(isAndroid: Boolean, lastfmAvailable: Boolean = false): List<String> = listOfNotNull(
    "user_interface",
    "content",
    "audio".takeIf { isAndroid },
    "playback",
    "listening_history",
    "lyrics",
    "AI",
    "spotify",
    "discord",
    "lastfm".takeIf { lastfmAvailable },
    "sponsor_block",
    "storage".takeIf { isAndroid },
    "backup",
    "about_us",
    "developer_option",
    "end",
)

/** Pin only once the in-list toolbar has scrolled away (or a later item is visible). */
internal fun shouldPinSettingsToolbar(firstItem: Int, scrollOffset: Int, toolbarHeight: Int): Boolean =
    firstItem > 0 || (toolbarHeight > 0 && scrollOffset >= toolbarHeight)
