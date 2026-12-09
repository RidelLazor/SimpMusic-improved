package com.maxrave.simpmusic.google

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

@Composable
internal actual fun rememberPoleGooglePlatform(revoker: GoogleTokenRevoker): PoleGooglePlatform? =
    remember(revoker) { GoogleDesktopPlatform(GoogleDesktopLogin(), revoker) }
