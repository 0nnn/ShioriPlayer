package com.asahi.shiori.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt

class AudioFadeEnvelopeTest {

    @Test
    fun pauseFadeOutRuns140MsMonotonicallyAndCompletesAtSilence() {
        val sampleRate = 48_000
        val expectedFrames = (sampleRate * AudioFadeEnvelope.DEFAULT_PAUSE_FADE_OUT_MS / 1000L).toInt()
        assertEquals(140L, AudioFadeEnvelope.DEFAULT_PAUSE_FADE_OUT_MS)
        assertEquals(6720, expectedFrames)

        val env = AudioFadeEnvelope(sampleRate)
        env.startFadeOut()
        assertEquals(AudioFadeState.FADING_OUT, env.state)
        assertFalse(env.isFadeOutComplete)

        var prev = 1.0f
        var maxStep = 0f
        for (i in 1..expectedFrames) {
            val g = env.nextFrameGain()
            assertTrue("Fade-out must be monotonically non-increasing at frame $i: $g > $prev", g <= prev + 1e-6f)
            maxStep = maxOf(maxStep, abs(prev - g))
            prev = g
            if (i < expectedFrames) {
                assertFalse("Should not finish early at frame $i", env.isFadeOutComplete)
            }
        }
        assertTrue(env.isFadeOutComplete)
        assertEquals(AudioFadeState.FADED_OUT, env.state)
        assertEquals(0f, env.currentGain, 0.0001f)
        // Smooth raised-cosine curve keeps per-frame step tiny (< 0.001)
        assertTrue("Expected smooth max frame delta < 0.001, got $maxStep", maxStep < 0.001f)
    }

    @Test
    fun midFlightReversalResumesSmoothlyWithoutJumpingToZero() {
        val sampleRate = 48_000
        val env = AudioFadeEnvelope(sampleRate)
        env.startFadeOut(durationMs = 140L)

        // Advance halfway through fade-out (~70 ms = 3360 frames)
        repeat(3360) { env.nextFrameGain() }
        val midGain = env.currentGain
        assertEquals(0.5f, midGain, 0.02f)

        // Reverse into fade-in: must climb smoothly from midGain without dropping to 0
        env.startFadeIn(durationMs = 140L)
        assertEquals(AudioFadeState.FADING_IN, env.state)
        val firstResumeGain = env.nextFrameGain()
        assertTrue("Must resume smoothly from ~$midGain, got $firstResumeGain", firstResumeGain >= midGain)
        assertTrue("Must not jump instantaneously to 1.0, got $firstResumeGain", firstResumeGain < midGain + 0.01f)

        repeat(6720) { env.nextFrameGain() }
        assertEquals(AudioFadeState.IDLE_FULL, env.state)
        assertEquals(1f, env.currentGain, 0.0001f)
    }

    @Test
    fun pcm16AndFloat32FadeOutputsMatchOnIdenticalConstantSignal() {
        val sampleRate = 48_000
        val frames = 7000
        val channels = 2
        val amplitude = 0.75f
        val pcmSample = (amplitude * 32767f).roundToInt().toShort()

        val floatSamples = FloatArray(frames * channels) { amplitude }
        val pcmBytes = ByteArray(frames * channels * 2)
        for (i in 0 until frames * channels) {
            val v = pcmSample.toInt()
            pcmBytes[i * 2] = (v and 0xFF).toByte()
            pcmBytes[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
        }

        val envFloat = AudioFadeEnvelope(sampleRate).apply { startFadeOut() }
        val envPcm = AudioFadeEnvelope(sampleRate).apply { startFadeOut() }

        envFloat.applyFloat32InPlace(floatSamples, 0, floatSamples.size, channels)
        envPcm.applyPcm16LeInPlace(pcmBytes, 0, pcmBytes.size, channels)

        assertTrue(envFloat.isFadeOutComplete)
        assertTrue(envPcm.isFadeOutComplete)

        for (i in 0 until frames * channels) {
            val lo = pcmBytes[i * 2].toInt() and 0xFF
            val hi = pcmBytes[i * 2 + 1].toInt()
            val decoded = ((hi shl 8) or lo) / 32767f
            assertEquals("Fade PCM16 vs Float32 mismatch at sample $i", floatSamples[i], decoded, 0.001f)
        }
        // Tail frames after 140 ms must be exact silence
        assertEquals(0f, floatSamples.last(), 0.0001f)
    }

    @Test
    fun clockEvaluationAndCrossfadeDuckingRespectEndpointsAndMonotonicity() {
        assertEquals(1f, AudioFadeEnvelope.evaluate(1f, 0f, elapsedMs = 0L, durationMs = 140L), 0.0001f)
        assertEquals(0.5f, AudioFadeEnvelope.evaluate(1f, 0f, elapsedMs = 70L, durationMs = 140L), 0.001f)
        assertEquals(0f, AudioFadeEnvelope.evaluate(1f, 0f, elapsedMs = 140L, durationMs = 140L), 0.0001f)
        assertEquals(0f, AudioFadeEnvelope.evaluate(1f, 0f, elapsedMs = 500L, durationMs = 140L), 0.0001f)
        assertEquals(0f, AudioFadeEnvelope.evaluate(1f, 0f, elapsedMs = 0L, durationMs = 0L), 0.0001f)

        assertEquals(1f, AudioFadeEnvelope.crossfadeDuckingGain(remainingMs = 2000L, windowMs = 2000L), 0.0001f)
        assertEquals(
            AudioFadeEnvelope.DEFAULT_CROSSFADE_FLOOR_GAIN,
            AudioFadeEnvelope.crossfadeDuckingGain(remainingMs = 0L, windowMs = 2000L),
            0.0001f
        )
        val midDuck = AudioFadeEnvelope.crossfadeDuckingGain(remainingMs = 1000L, windowMs = 2000L)
        assertTrue("Expected smooth midpoint ducking between floor and 1.0, got $midDuck", midDuck in 0.45f..0.60f)
    }
}
