package com.maxrave.simpmusic.expect

/**
 * Desktop: download and apply update in place, then return true (caller should exit).
 * Other platforms: return false so caller can fall back to opening the download URL.
 */
expect suspend fun applyPoleUpdate(downloadUrl: String, version: String): Boolean
