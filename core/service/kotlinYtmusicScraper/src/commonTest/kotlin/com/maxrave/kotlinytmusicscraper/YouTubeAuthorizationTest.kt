package com.maxrave.kotlinytmusicscraper

import com.maxrave.kotlinytmusicscraper.utils.parseCookieString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class YouTubeAuthorizationTest {
    @Test
    fun usesUnixSecondsAndEitherSapisidCookie() {
        val expected = "SAPISIDHASH 1700000000_960b030a712ec6cbf3d93a9105d0cda7467942f7"
        assertEquals(expected, youtubeAuthorization("SID=fake; SAPISID=fake-secret", 1700000000))
        assertEquals(expected, youtubeAuthorization("SID=fake;__Secure-3PAPISID=fake-secret", 1700000000))
        assertEquals(expected, youtubeAuthorization("__Secure-1PAPISID=fake-secret", 1700000000))
        // Different legacy and modern values must prefer the 3P session value.
        assertEquals(expected, youtubeAuthorization("SAPISID=other;__Secure-3PAPISID=fake-secret", 1700000000))
    }

    @Test
    fun missingOrEmptyCredentialsDoNotGenerateAuthorization() {
        assertNull(youtubeAuthorization("SID=fake", 1700000000))
        assertNull(youtubeAuthorization("SAPISID=; __Secure-3PAPISID=", 1700000000))
    }

    @Test
    fun cookiesCanContainEqualsAndOmitSpaces() {
        assertEquals(mapOf("a" to "x=y", "b" to "z"), parseCookieString("a=x=y;b=z; malformed"))
    }
}
