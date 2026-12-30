package com.asahi.shiori.ui.nowplaying

/**
 * Shared sub-page enum for NowPlaying across Android (Portrait + Landscape) and Desktop.
 */
enum class NowPlayingPage {
    ALBUM,
    LYRIC,
    QUEUE
}

/**
 * Formats seconds as `m:ss` or `h:mm:ss` for NowPlaying progress timers and track details.
 */
fun formatTime(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    val hrs = safe / 3600L
    val mins = (safe % 3600L) / 60L
    val secs = safe % 60L
    val secStr = if (secs < 10L) "0$secs" else "$secs"
    return if (hrs > 0L) {
        val minStr = if (mins < 10L) "0$mins" else "$mins"
        "$hrs:$minStr:$secStr"
    } else {
        "$mins:$secStr"
    }
}
