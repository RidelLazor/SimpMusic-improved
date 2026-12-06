package com.maxrave.simpmusic.viewModel

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HomeRefreshInputsTest {
    @Test
    fun oneInitialRefreshAndAnotherForEachRealInputChange() = runBlocking {
        val location = MutableStateFlow("ID")
        val language = MutableStateFlow("en")
        val cookie = MutableStateFlow("")
        val params = MutableStateFlow<String?>(null)
        val seen = Channel<HomeRefreshInputs>(Channel.UNLIMITED)
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            homeRefreshInputs(location, language, cookie, params).collect { seen.send(it) }
        }
        suspend fun next() = withTimeout(2_000) { seen.receive() }
        assertEquals(HomeRefreshInputs("ID", "en", "", null), next())
        location.value = "US"
        assertEquals(HomeRefreshInputs("US", "en", "", null), next())
        language.value = "id"
        assertEquals(HomeRefreshInputs("US", "id", "", null), next())
        cookie.value = "session"
        assertEquals(HomeRefreshInputs("US", "id", "session", null), next())
        params.value = "relax"
        assertEquals(HomeRefreshInputs("US", "id", "session", "relax"), next())
        params.value = "relax"
        assertNull(withTimeoutOrNull(100) { seen.receive() })
        job.cancel()
        seen.close()
        Unit // JUnit requires a void-returning test method.
    }
}
