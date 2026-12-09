package com.maxrave.domain.data.model.cookie

import com.maxrave.domain.extension.toNetscapeFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WebViewCookieSafetyTest {
    @Test fun limitsExportToYouTubeDomains() {
        assertTrue(isYouTubeCookieDomain(".youtube.com"))
        assertTrue(isYouTubeCookieDomain("music.youtube.com"))
        assertFalse(isYouTubeCookieDomain("youtube.com.example.org"))
        assertFalse(isYouTubeCookieDomain("notyoutube.com"))
        assertFalse(isYouTubeCookieDomain(".google.com"))
    }

    @Test fun convertsChromiumEpochToNetscapeUnixSeconds() {
        assertEquals(1700000000L, webViewExpiryUnixSeconds(13344473600000000L))
        assertEquals(0L, webViewExpiryUnixSeconds(0))
        assertEquals(0L, webViewExpiryUnixSeconds(-1))
        assertEquals(1L, webViewExpiryUnixSeconds(1))
    }

    @Test fun preservesHostScopeAndHttpOnlyInExport() {
        val cookie = CookieItem.Content(domain = "music.youtube.com", name = "example", value = "value",
            isSecure = true, expiresUtc = 1700000000, hostKey = "music.youtube.com", path = "/", isHttpOnly = true)
        assertEquals("#HttpOnly_music.youtube.com\tFALSE\t/\tTRUE\t1700000000\texample\tvalue", cookie.toNetscapeFormat())
        assertTrue(cookie.copy(domain = ".youtube.com").toNetscapeFormat().startsWith("#HttpOnly_.youtube.com\tTRUE\t"))
    }

    @Test fun rejectsControlsFromCookieFileFields() {
        assertTrue(isSafeCookieField("ordinary=value"))
        assertFalse(isSafeCookieField("a\tb"))
        assertFalse(isSafeCookieField("a\nb"))
    }
}
