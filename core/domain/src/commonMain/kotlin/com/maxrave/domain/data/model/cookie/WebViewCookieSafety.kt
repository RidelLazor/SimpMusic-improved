package com.maxrave.domain.data.model.cookie

/** Only YouTube-owned domains are needed for the YouTube Music login export. */
fun isYouTubeCookieDomain(host: String): Boolean {
    val normalized = host.removePrefix(".").lowercase()
    return normalized == "youtube.com" || normalized.endsWith(".youtube.com")
}

/** Chromium stores cookie expiry in microseconds since 1601; Netscape uses Unix seconds. */
fun webViewExpiryUnixSeconds(chromiumMicros: Long): Long =
    if (chromiumMicros <= 0) 0L else ((chromiumMicros / 1_000_000L) - 11_644_473_600L).coerceAtLeast(1L)

/** Reject data that could create extra Netscape cookie-file columns or rows. */
fun isSafeCookieField(value: String): Boolean = value.none { it < ' ' || it == '\u007f' }
