package com.asahi.shiori

import android.app.ActivityManager
import android.app.Application
import android.os.Build
import android.os.Process
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.request.crossfade
import com.asahi.shiori.playback.PlaybackController
import dagger.hilt.android.HiltAndroidApp
import java.io.File
import javax.inject.Inject
import kotlin.system.exitProcess

@HiltAndroidApp
class ShioriApplication : Application(), SingletonImageLoader.Factory {

    @Inject
    lateinit var playbackController: PlaybackController

    override fun onCreate() {
        super.onCreate()

        val crashProcess = isCrashProcess()
        if (!crashProcess) {
            Thread.setDefaultUncaughtExceptionHandler { _, e ->
                CrashActivity.startActivity(this, e.stackTraceToString())
                Process.killProcess(Process.myPid())
                exitProcess(1)
            }
            playbackController.connect()
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "image_cache"))
                    .maxSizeBytes(128L * 1024L * 1024L)
                    .build()
            }
            .crossfade(true)
            .build()
    }

    private fun isCrashProcess(): Boolean {
        val name = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            getProcessName()
        } else {
            val pid = Process.myPid()
            val am = getSystemService(ACTIVITY_SERVICE) as? ActivityManager
            am?.runningAppProcesses?.firstOrNull { it.pid == pid }?.processName
        }
        return name?.endsWith(":crash") == true
    }
}
