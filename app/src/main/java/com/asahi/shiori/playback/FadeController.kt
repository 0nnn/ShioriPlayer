package com.asahi.shiori.playback

import android.os.SystemClock
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Service-owned volume fade & crossfade coordinator.
 *
 * Uses a coroutine clock ramp ([SystemClock.elapsedRealtime]) rather than [android.animation.ValueAnimator]
 * so fades never stall when the screen is off in Doze or when system animator duration scale is 0.
 */
class FadeController(
    private val scope: CoroutineScope,
    private val defaultFadeDurationMs: Long = AudioFadeEnvelope.DEFAULT_PAUSE_FADE_OUT_MS
) {
    private var fadeJob: Job? = null

    @Volatile
    var isFadingToPause: Boolean = false
        private set

    fun fadePlay(player: ExoPlayer, fadeEnabled: Boolean) {
        cancelFadeJob()
        isFadingToPause = false
        if (!fadeEnabled) {
            player.volume = 1f
            player.play()
            return
        }
        val startVol = player.volume.coerceIn(0f, 1f)
        player.play()
        animateVolume(
            player = player,
            from = startVol,
            to = 1f,
            durationMs = defaultFadeDurationMs
        )
    }

    fun fadePause(player: ExoPlayer, fadeEnabled: Boolean) {
        cancelFadeJob()
        if (!fadeEnabled) {
            isFadingToPause = false
            player.pause()
            player.volume = 1f
            return
        }
        isFadingToPause = true
        val startVol = player.volume.coerceIn(0f, 1f)
        animateVolume(
            player = player,
            from = startVol,
            to = 0f,
            durationMs = defaultFadeDurationMs,
            onCompleted = {
                isFadingToPause = false
                player.pause()
                player.volume = 1f
            }
        )
    }

    fun crossfadeIn(player: ExoPlayer, durationMs: Long) {
        cancelFadeJob()
        isFadingToPause = false
        if (durationMs <= 0L) {
            player.volume = 1f
            return
        }
        animateVolume(
            player = player,
            from = player.volume.coerceIn(0.05f, 1f),
            to = 1f,
            durationMs = durationMs
        )
    }

    fun applyCrossfadeDucking(player: ExoPlayer, targetVolume: Float) {
        if (fadeJob?.isActive == true || isFadingToPause) return
        player.volume = targetVolume.coerceIn(AudioFadeEnvelope.DEFAULT_CROSSFADE_FLOOR_GAIN, 1f)
    }

    fun cancel(player: ExoPlayer? = null, resetVolume: Boolean = false) {
        cancelFadeJob()
        isFadingToPause = false
        if (resetVolume && player != null) {
            runCatching { player.volume = 1f }
        }
    }

    private fun cancelFadeJob() {
        fadeJob?.cancel()
        fadeJob = null
    }

    private fun animateVolume(
        player: ExoPlayer,
        from: Float,
        to: Float,
        durationMs: Long,
        onCompleted: (() -> Unit)? = null
    ) {
        val safeDuration = durationMs.coerceAtLeast(1L)
        val job = scope.launch {
            val startMs = SystemClock.elapsedRealtime()
            while (isActive) {
                val elapsed = SystemClock.elapsedRealtime() - startMs
                val vol = AudioFadeEnvelope.evaluate(
                    from = from,
                    to = to,
                    elapsedMs = elapsed,
                    durationMs = safeDuration
                )
                val ok = runCatching { player.volume = vol }.isSuccess
                if (!ok) return@launch
                if (elapsed >= safeDuration) {
                    break
                }
                delay(16L)
            }
            if (isActive) {
                fadeJob = null
                onCompleted?.invoke()
            }
        }
        fadeJob = job
    }
}
