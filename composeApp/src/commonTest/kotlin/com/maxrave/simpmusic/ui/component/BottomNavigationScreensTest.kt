package com.maxrave.simpmusic.ui.component

import kotlin.test.Test
import kotlin.test.assertEquals

class BottomNavigationScreensTest {
    @Test fun primaryDestinationsRemainTogether() {
        assertEquals(listOf(BottomNavScreen.Home, BottomNavScreen.Search, BottomNavScreen.Library), bottomNavigationScreens(false, false))
        assertEquals(listOf(BottomNavScreen.Home, BottomNavScreen.Search, BottomNavScreen.Library, BottomNavScreen.MixForYou, BottomNavScreen.Analytics), bottomNavigationScreens(true, true))
        assertEquals(listOf(BottomNavScreen.Home, BottomNavScreen.Search, BottomNavScreen.Library, BottomNavScreen.Analytics), bottomNavigationScreens(true, false))
    }
}
