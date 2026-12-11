package com.maxrave.simpmusic.google

import java.io.File

internal actual object PoleTrialMode {
    actual val enabled: Boolean by lazy {
        System.getProperty("polemusic.trial") == "1" ||
            System.getenv("POLEMUSIC_TRIAL") == "1" ||
            File("trial.mode").exists() ||
            File(System.getProperty("compose.application.resources.dir") ?: ".", "trial.mode").exists()
    }
    actual val listenTogetherLimitMs: Long = 60_000L
}
