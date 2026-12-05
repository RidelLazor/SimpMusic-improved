package com.maxrave.simpmusic.viewModel

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** A provider and its fallbacks are one request; only the newest may publish lyrics. */
internal class LatestLyricsRequest(private val scope: CoroutineScope) {
    private var job: Job? = null

    fun cancel() {
        job?.cancel()
        job = null
    }

    fun launch(block: suspend CoroutineScope.() -> Unit) {
        cancel()
        job = scope.launch(block = block)
    }
}
