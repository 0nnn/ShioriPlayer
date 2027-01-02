package com.asahi.shiori.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRouter2
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/**
 * Manages system music stream volume, active external output routing via [AudioDeviceCallback]
 * (no deprecated BluetoothAdapter reflection or BLUETOOTH_CONNECT crashes), and launches the
 * OS media output switcher dialog.
 */
@Singleton
class AudioOutputRepository @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    val maxVolume: Int
        get() = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)

    private val mediaVolume = SystemMediaVolume(::readCurrentVolumeFraction) { fraction ->
        runCatching {
            val step = (fraction * maxVolume).roundToInt()
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0)
        }
    }
    val volumeFraction: StateFlow<Float> = mediaVolume.fraction

    private val _activeExternalDeviceName = MutableStateFlow(detectActiveExternalDeviceName())
    val activeExternalDeviceName: StateFlow<String?> = _activeExternalDeviceName.asStateFlow()

    // The Android player and the shared port can observe the same singleton concurrently.
    private var observers = 0

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            _activeExternalDeviceName.value = detectActiveExternalDeviceName()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            _activeExternalDeviceName.value = detectActiveExternalDeviceName()
        }
    }

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == VOLUME_CHANGED_ACTION) {
                syncVolumeNow()
            }
        }
    }

    @Synchronized
    fun startObserving() {
        observers++
        if (observers > 1) return
        syncVolumeNow()
        _activeExternalDeviceName.value = detectActiveExternalDeviceName()
        runCatching {
            audioManager.registerAudioDeviceCallback(deviceCallback, mainHandler)
        }
        runCatching {
            val filter = IntentFilter(VOLUME_CHANGED_ACTION)
            ContextCompat.registerReceiver(
                context,
                volumeReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
    }

    @Synchronized
    fun stopObserving() {
        if (observers == 0) return
        observers--
        if (observers > 0) return
        runCatching { audioManager.unregisterAudioDeviceCallback(deviceCallback) }
        runCatching { context.unregisterReceiver(volumeReceiver) }
    }

    fun syncVolumeNow() = mediaVolume.refresh()

    fun setVolumeFraction(fraction: Float) = mediaVolume.setFromUser(fraction)

    fun openSystemOutputSwitcher() {
        val manufacturer = Build.MANUFACTURER.lowercase()
        when {
            manufacturer.contains("xiaomi") -> {
                val intent = Intent().apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    setClassName(
                        "miui.systemui.plugin",
                        "miui.systemui.miplay.MiPlayDetailActivity"
                    )
                }
                if (tryStartActivity(intent)) return
            }
            manufacturer.contains("samsung") -> {
                val intent = Intent().apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    setClassName(
                        "com.samsung.android.mdx.quickboard",
                        "com.samsung.android.mdx.quickboard.view.MediaActivity"
                    )
                }
                if (tryStartActivity(intent)) return
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            if (openAndroid14OutputSwitcher()) return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent().apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                action = "com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG"
                setPackage("com.android.systemui")
                putExtra("package_name", context.packageName)
            }
            if (startSystemActivity(intent)) return
        }
        val legacyIntent = Intent().apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
            action = "com.android.settings.panel.action.MEDIA_OUTPUT"
            putExtra("com.android.settings.panel.extra.PACKAGE_NAME", context.packageName)
        }
        startSystemActivity(legacyIntent)
    }

    private fun readCurrentVolumeFraction(): Float {
        return runCatching {
            audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume.toFloat()
        }.getOrDefault(0.5f).coerceIn(0f, 1f)
    }

    private fun detectActiveExternalDeviceName(): String? {
        val outputs = runCatching {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        }.getOrNull() ?: return null

        val preferred = outputs.firstOrNull { device ->
            when (device.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_SPEAKER,
                AudioDeviceInfo.TYPE_BLE_BROADCAST,
                AudioDeviceInfo.TYPE_HEARING_AID,
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_USB_DEVICE -> true
                else -> false
            }
        } ?: return null

        val rawName = preferred.productName?.toString()?.trim()
        return rawName?.takeIf { it.isNotEmpty() } ?: when (preferred.type) {
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Headphones"
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE -> "USB Audio"
            else -> "Bluetooth"
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun openAndroid14OutputSwitcher(): Boolean {
        return runCatching {
            MediaRouter2.getInstance(context).showSystemOutputSwitcher()
        }.getOrDefault(false)
    }

    private fun startSystemActivity(intent: Intent): Boolean {
        val resolved = context.packageManager.queryIntentActivities(intent, 0)
        for (info in resolved) {
            val appInfo = info.activityInfo?.applicationInfo
            if (appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0) {
                if (tryStartActivity(intent)) return true
            }
        }
        return false
    }

    private fun tryStartActivity(intent: Intent): Boolean {
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    companion object {
        private const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
    }
}
