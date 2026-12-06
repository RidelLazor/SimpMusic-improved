package com.maxrave.simpmusic.ui.screen.home

/** Must match the order of the LazyColumn's keyed items, including platform-only sections. */
internal fun settingSectionKeys(isAndroid: Boolean): List<String> = listOfNotNull(
    "user_interface",
    "content",
    "audio".takeIf { isAndroid },
    "playback",
    "listening_history",
    "lyrics",
    "AI",
    "animated_artwork",
    "sponsor_block",
    "storage".takeIf { isAndroid },
    "backup",
    "about_us",
    "developer_option",
    "end",
)
