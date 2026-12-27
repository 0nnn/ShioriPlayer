package com.asahi.shiori

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.asahi.shiori.data.repository.SettingsRepository
import com.asahi.shiori.di.ApplicationScope
import com.asahi.shiori.lyrics.ruby.RubyDictRepository
import com.asahi.shiori.playback.PlaybackController
import com.asahi.shiori.playback.SleepTimerManager
import com.asahi.shiori.ui.app.FlamingoApp
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var sleepTimerManager: SleepTimerManager

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var rubyDictRepository: RubyDictRepository

    @Inject
    lateinit var playbackController: PlaybackController

    @Inject
    @ApplicationScope
    lateinit var appScope: CoroutineScope

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lifecycleScope.launch {
            sleepTimerManager.exitAppEvents.collect {
                finishAndRemoveTask()
            }
        }
        if (savedInstanceState == null) {
            appScope.launch {
                val settings = settingsRepository.readSettingsOnce()
                if (settings.onlineRubyDictEnabled) {
                    val outcome = rubyDictRepository.syncWithOutcome(settings.rubyDictRepoUrl)
                    if (outcome == RubyDictRepository.SyncOutcome.UPDATED &&
                        playbackController.state.value.currentTrack != null
                    ) {
                        playbackController.reloadCurrentLyrics()
                    }
                }
            }
        }
        setContent {
            FlamingoApp()
        }
    }
}
