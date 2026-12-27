package com.asahi.shiori.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import androidx.media3.common.C
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Configures Android 14+ (API 34+) bit-perfect USB DAC mixer attributes via
 * [AudioManager.setPreferredMixerAttributes] so Hi-Res PCM bypasses the system
 * software resampler when a compatible USB audio output device is connected.
 */
@Singleton
class UsbBitPerfectController @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var enabled: Boolean = false
    private var lastSampleRateHz: Int = 0
    private var lastChannelCount: Int = 2
    private var lastPcmEncoding: Int = C.ENCODING_PCM_16BIT
    private var configuredDevice: AudioDeviceInfo? = null
    private var callbackRegistered: Boolean = false

    private val mediaAudioAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            if (enabled) applyIfSupported()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            val active = configuredDevice
            if (active != null && removedDevices?.any { it.id == active.id } == true) {
                configuredDevice = null
            }
            if (enabled) applyIfSupported()
        }
    }

    fun setEnabled(enable: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        if (enabled == enable) return
        enabled = enable
        if (enable) {
            registerCallback()
            applyIfSupported()
        } else {
            clearCurrent()
            unregisterCallback()
        }
    }

    fun onTrackFormatChanged(sampleRateHz: Int, channelCount: Int, pcmEncoding: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        if (sampleRateHz <= 0) return
        val changed = sampleRateHz != lastSampleRateHz ||
            channelCount != lastChannelCount ||
            pcmEncoding != lastPcmEncoding
        lastSampleRateHz = sampleRateHz
        lastChannelCount = channelCount.coerceAtLeast(1)
        lastPcmEncoding = pcmEncoding
        if (enabled && changed) {
            applyIfSupported()
        }
    }

    fun release() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        clearCurrent()
        unregisterCallback()
        enabled = false
    }

    private fun registerCallback() {
        if (callbackRegistered) return
        callbackRegistered = true
        runCatching {
            audioManager.registerAudioDeviceCallback(deviceCallback, mainHandler)
        }
    }

    private fun unregisterCallback() {
        if (!callbackRegistered) return
        callbackRegistered = false
        runCatching {
            audioManager.unregisterAudioDeviceCallback(deviceCallback)
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun applyIfSupported() {
        val usbDevice = findUsbOutputDevice()
        if (usbDevice == null) {
            clearCurrent()
            return
        }
        if (configuredDevice != null && configuredDevice?.id != usbDevice.id) {
            clearCurrent()
        }
        val sampleRate = lastSampleRateHz
        if (sampleRate <= 0) return

        val desiredEncoding = toAndroidEncoding(lastPcmEncoding)
        val desiredChannelMask = toAndroidChannelMask(lastChannelCount)
        val supported = runCatching {
            audioManager.getSupportedMixerAttributes(usbDevice)
        }.getOrDefault(emptyList())

        val bitPerfectOptions = supported.filter {
            it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT
        }
        if (bitPerfectOptions.isEmpty()) return

        val chosen = bitPerfectOptions.firstOrNull { attrs ->
            val fmt = attrs.format
            fmt.sampleRate == sampleRate &&
                fmt.channelMask == desiredChannelMask &&
                fmt.encoding == desiredEncoding
        } ?: bitPerfectOptions.firstOrNull { attrs ->
            val fmt = attrs.format
            fmt.sampleRate == sampleRate && fmt.channelMask == desiredChannelMask
        } ?: bitPerfectOptions.firstOrNull { attrs ->
            attrs.format.sampleRate == sampleRate
        } ?: return

        val applied = runCatching {
            audioManager.setPreferredMixerAttributes(mediaAudioAttributes, usbDevice, chosen)
        }.getOrDefault(false)
        if (applied) {
            configuredDevice = usbDevice
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun clearCurrent() {
        val device = configuredDevice ?: findUsbOutputDevice()
        if (device != null) {
            runCatching {
                audioManager.clearPreferredMixerAttributes(mediaAudioAttributes, device)
            }
        }
        configuredDevice = null
    }

    private fun findUsbOutputDevice(): AudioDeviceInfo? {
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
    }

    private fun toAndroidEncoding(media3Encoding: Int): Int = when (media3Encoding) {
        C.ENCODING_PCM_FLOAT -> AudioFormat.ENCODING_PCM_FLOAT
        C.ENCODING_PCM_32BIT -> AudioFormat.ENCODING_PCM_32BIT
        C.ENCODING_PCM_24BIT -> AudioFormat.ENCODING_PCM_24BIT_PACKED
        else -> AudioFormat.ENCODING_PCM_16BIT
    }

    private fun toAndroidChannelMask(channels: Int): Int = when (channels) {
        1 -> AudioFormat.CHANNEL_OUT_MONO
        else -> AudioFormat.CHANNEL_OUT_STEREO
    }
}
