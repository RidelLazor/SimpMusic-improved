package com.maxrave.simpmusic.ui.screen.home

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class SettingNavigationTest {
    @Test fun androidShortcutsPointToActualItemOrder() {
        val sections = settingSectionKeys(true)
        assertEquals(0, sections.indexOf("user_interface"))
        assertEquals(3, sections.indexOf("playback"))
        assertEquals(5, sections.indexOf("lyrics"))
        assertEquals(10, sections.indexOf("storage"))
        assertEquals(11, sections.indexOf("backup"))
        assertEquals(sections.size, sections.toSet().size)
    }
    @Test fun desktopSkipsAndroidOnlySections() {
        val sections = settingSectionKeys(false)
        assertFalse("audio" in sections)
        assertFalse("storage" in sections)
        assertEquals(2, sections.indexOf("playback"))
        assertEquals(4, sections.indexOf("lyrics"))
        assertEquals(9, sections.indexOf("backup"))
    }
    @Test fun lastfmAvailabilityShiftsFollowingShortcuts() {
        val sections = settingSectionKeys(isAndroid = true, lastfmAvailable = true)
        assertEquals(9, sections.indexOf("lastfm"))
        assertEquals(11, sections.indexOf("storage"))
        assertEquals(12, sections.indexOf("backup"))
    }
    @Test fun pinnedToolbarAppearsAfterOriginalHasScrolledAway() {
        assertFalse(shouldPinSettingsToolbar(0, 0, 56))
        assertFalse(shouldPinSettingsToolbar(0, 55, 56))
        assertEquals(true, shouldPinSettingsToolbar(0, 56, 56))
        assertEquals(true, shouldPinSettingsToolbar(1, 0, 56))
        assertFalse(shouldPinSettingsToolbar(0, 20, 0))
    }
}
