package com.asahi.shiori.playback

import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.domain.model.ReplayGainMode
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pure multiplatform ReplayGain loudness normalization calculator.
 *
 * Supports OFF, TRACK, ALBUM, and AUTO modes, +/-12 dB preamp and fallback gain,
 * optional peak-based anti-clipping, and non-finite metadata guards.
 */
object ReplayGainCalculator {
    const val MIN_PREAMP_DB: Float = -12f
    const val MAX_PREAMP_DB: Float = 12f
    const val MIN_GAIN: Float = 0.05f
    const val MAX_GAIN: Float = 4.0f

    fun computeLinearGain(
        mode: ReplayGainMode,
        trackGainDb: Float?,
        trackPeak: Float?,
        albumGainDb: Float?,
        albumPeak: Float?,
        preampDb: Float,
        fallbackGainDb: Float,
        preventClipping: Boolean,
        preferAlbumInAuto: Boolean
    ): Float {
        if (mode == ReplayGainMode.OFF) return 1f

        val validTrackGain = trackGainDb?.takeIf { it.isFinite() }
        val validTrackPeak = trackPeak?.takeIf { it.isFinite() && it > 0f }
        val validAlbumGain = albumGainDb?.takeIf { it.isFinite() }
        val validAlbumPeak = albumPeak?.takeIf { it.isFinite() && it > 0f }

        val safePreamp = preampDb.takeIf { it.isFinite() }?.coerceIn(MIN_PREAMP_DB, MAX_PREAMP_DB) ?: 0f
        val safeFallback = fallbackGainDb.takeIf { it.isFinite() }?.coerceIn(MIN_PREAMP_DB, MAX_PREAMP_DB) ?: 0f

        val selectedGainDb: Float?
        val selectedPeak: Float?
        when (mode) {
            ReplayGainMode.OFF -> {
                selectedGainDb = null
                selectedPeak = null
            }
            ReplayGainMode.TRACK -> {
                if (validTrackGain != null) {
                    selectedGainDb = validTrackGain
                    selectedPeak = validTrackPeak
                } else {
                    selectedGainDb = validAlbumGain
                    selectedPeak = validAlbumPeak
                }
            }
            ReplayGainMode.ALBUM -> {
                if (validAlbumGain != null) {
                    selectedGainDb = validAlbumGain
                    selectedPeak = validAlbumPeak
                } else {
                    selectedGainDb = validTrackGain
                    selectedPeak = validTrackPeak
                }
            }
            ReplayGainMode.AUTO -> {
                if (preferAlbumInAuto) {
                    if (validAlbumGain != null) {
                        selectedGainDb = validAlbumGain
                        selectedPeak = validAlbumPeak
                    } else {
                        selectedGainDb = validTrackGain
                        selectedPeak = validTrackPeak
                    }
                } else {
                    if (validTrackGain != null) {
                        selectedGainDb = validTrackGain
                        selectedPeak = validTrackPeak
                    } else {
                        selectedGainDb = validAlbumGain
                        selectedPeak = validAlbumPeak
                    }
                }
            }
        }

        val totalDb = if (selectedGainDb != null) {
            selectedGainDb + safePreamp
        } else {
            safeFallback
        }

        var linear = 10.0.pow(totalDb / 20.0).toFloat()
        if (!linear.isFinite()) return 1f
        if (preventClipping && selectedPeak != null && linear * selectedPeak > 1f) {
            linear = 1f / selectedPeak
        }
        return linear.coerceIn(MIN_GAIN, MAX_GAIN)
    }

    fun computeLinearGain(
        track: MediaTrack?,
        settings: AppSettings,
        preferAlbumInAuto: Boolean = false
    ): Float {
        if (track == null) return 1f
        return computeLinearGain(
            mode = settings.replayGainMode,
            trackGainDb = track.replayGainTrackGainDb,
            trackPeak = track.replayGainTrackPeak,
            albumGainDb = track.replayGainAlbumGainDb,
            albumPeak = track.replayGainAlbumPeak,
            preampDb = settings.replayGainPreampDb,
            fallbackGainDb = settings.replayGainFallbackGainDb,
            preventClipping = settings.replayGainPreventClipping,
            preferAlbumInAuto = preferAlbumInAuto
        )
    }

    /**
     * AUTO mode prefers album gain when playing sequentially (shuffle off) and an adjacent item
     * in the queue shares the same non-blank album title.
     */
    fun shouldPreferAlbumInAuto(
        previousAlbum: String?,
        currentAlbum: String?,
        nextAlbum: String?,
        shuffleEnabled: Boolean
    ): Boolean {
        if (shuffleEnabled) return false
        val album = currentAlbum?.takeIf { it.isNotBlank() } ?: return false
        return previousAlbum == album || nextAlbum == album
    }

    fun shouldPreferAlbumInAuto(
        queueAlbums: List<String?>,
        currentIndex: Int,
        shuffleEnabled: Boolean
    ): Boolean {
        if (currentIndex !in queueAlbums.indices) return false
        return shouldPreferAlbumInAuto(
            previousAlbum = queueAlbums.getOrNull(currentIndex - 1),
            currentAlbum = queueAlbums[currentIndex],
            nextAlbum = queueAlbums.getOrNull(currentIndex + 1),
            shuffleEnabled = shuffleEnabled
        )
    }
}

/**
 * Zero-allocation smooth per-frame linear gain ramp shared across PCM16 and Float32 pipelines.
 *
 * Smooths gain changes over ~12 ms to prevent audible clicks on track transitions, volume moves,
 * or ReplayGain preamp tweaks.
 */
class GainRampProcessor {
    private var currentGain: Float = 1f
    private var rampStepPerFrame: Float = 0.002f

    val currentLinearGain: Float
        get() = currentGain

    fun configure(sampleRateHz: Int, rampDurationMs: Float = DEFAULT_RAMP_MS) {
        val safeSr = sampleRateHz.coerceAtLeast(8_000).toFloat()
        val rampFrames = (safeSr * (rampDurationMs / 1000f)).coerceAtLeast(64f)
        rampStepPerFrame = 1f / rampFrames
    }

    fun isBypassed(targetLinearGain: Float): Boolean {
        val safeTarget = sanitizeGain(targetLinearGain)
        if (abs(safeTarget - 1f) < UNITY_EPSILON && abs(currentGain - 1f) < UNITY_EPSILON) {
            currentGain = 1f
            return true
        }
        return false
    }

    fun flush(snapGain: Float = 1f) {
        currentGain = sanitizeGain(snapGain)
    }

    fun reset() {
        currentGain = 1f
    }

    fun stepFrameGain(targetLinearGain: Float): Float {
        val target = sanitizeGain(targetLinearGain)
        val diff = target - currentGain
        currentGain = if (abs(diff) <= rampStepPerFrame) {
            target
        } else if (diff > 0f) {
            currentGain + rampStepPerFrame
        } else {
            currentGain - rampStepPerFrame
        }
        return currentGain
    }

    fun processPcm16LeInPlace(
        buffer: ByteArray,
        offset: Int,
        byteLength: Int,
        channels: Int,
        targetLinearGain: Float
    ) {
        if (byteLength <= 0 || isBypassed(targetLinearGain)) return
        val safeChannels = channels.coerceAtLeast(1)
        val frameBytes = safeChannels * 2
        val end = (offset + byteLength).coerceAtMost(buffer.size)
        val target = sanitizeGain(targetLinearGain)
        var pos = offset.coerceAtLeast(0)
        var gain = currentGain
        val step = rampStepPerFrame

        while (pos + frameBytes <= end) {
            val diff = target - gain
            gain = if (abs(diff) <= step) target else if (diff > 0f) gain + step else gain - step
            var c = 0
            while (c < safeChannels) {
                val idx = pos + c * 2
                val lo = buffer[idx].toInt() and 0xFF
                val hi = buffer[idx + 1].toInt()
                val sample = (hi shl 8) or lo
                val scaled = (sample * gain).roundToInt().coerceIn(-32768, 32767)
                buffer[idx] = (scaled and 0xFF).toByte()
                buffer[idx + 1] = ((scaled shr 8) and 0xFF).toByte()
                c++
            }
            pos += frameBytes
        }
        currentGain = gain
    }

    fun processPcm16InPlace(
        samples: ShortArray,
        offset: Int,
        sampleCount: Int,
        channels: Int,
        targetLinearGain: Float
    ) {
        if (sampleCount <= 0 || isBypassed(targetLinearGain)) return
        val safeChannels = channels.coerceAtLeast(1)
        val end = (offset + sampleCount).coerceAtMost(samples.size)
        val target = sanitizeGain(targetLinearGain)
        var pos = offset.coerceAtLeast(0)
        var gain = currentGain
        val step = rampStepPerFrame

        while (pos + safeChannels <= end) {
            val diff = target - gain
            gain = if (abs(diff) <= step) target else if (diff > 0f) gain + step else gain - step
            var c = 0
            while (c < safeChannels) {
                val scaled = (samples[pos + c].toFloat() * gain).roundToInt().coerceIn(-32768, 32767)
                samples[pos + c] = scaled.toShort()
                c++
            }
            pos += safeChannels
        }
        currentGain = gain
    }

    fun processFloat32InPlace(
        samples: FloatArray,
        offset: Int,
        sampleCount: Int,
        channels: Int,
        targetLinearGain: Float
    ) {
        if (sampleCount <= 0 || isBypassed(targetLinearGain)) return
        val safeChannels = channels.coerceAtLeast(1)
        val end = (offset + sampleCount).coerceAtMost(samples.size)
        val target = sanitizeGain(targetLinearGain)
        var pos = offset.coerceAtLeast(0)
        var gain = currentGain
        val step = rampStepPerFrame

        while (pos + safeChannels <= end) {
            val diff = target - gain
            gain = if (abs(diff) <= step) target else if (diff > 0f) gain + step else gain - step
            var c = 0
            while (c < safeChannels) {
                samples[pos + c] = (samples[pos + c] * gain).coerceIn(-1f, 1f)
                c++
            }
            pos += safeChannels
        }
        currentGain = gain
    }

    private fun sanitizeGain(gain: Float): Float =
        if (gain.isFinite()) gain.coerceIn(0f, ReplayGainCalculator.MAX_GAIN) else 1f

    companion object {
        const val DEFAULT_RAMP_MS: Float = 12f
        const val UNITY_EPSILON: Float = 0.0005f
    }
}
