package com.maxrave.simpmusic.google

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** The build points at the reviewed, owned account origin; nothing else may be substituted. */
class PoleAccountRuntimeTest {
    @Test fun accountServiceUsesExplicitHttpsOrigin() {
        assertEquals("https://account.polemusic.cc.cd", PoleAccountConfiguration.SERVICE_ORIGIN)
        assertNotNull(PoleAccountRuntime.configured)
    }
}
