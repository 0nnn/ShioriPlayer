package com.asahi.shiori.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.asahi.shiori.data.datastore.SettingsDataStore
import com.asahi.shiori.domain.model.LyricWeight
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Files

class LyricSettingsDataStoreTest {
    @Test
    fun resetRestoresOnlyLyricPageDefaults() = runBlocking {
        val dir = Files.createTempDirectory("shiori-lyrics").toFile()
        val job = SupervisorJob()
        try {
            val store = SettingsDataStore(PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.IO + job)
            ) { dir.resolve("settings.preferences_pb") })
            store.setTrackLyricOffsetMs("content://song", -350)
            store.setOnlineRubyDictEnabled(true)
            val before = store.settings.first()
            store.setLyricFontSizeSp(18.5f)
            store.setLyricWeight(LyricWeight.BLACK)
            store.setLyricLineBalance(true)
            store.setLyricBlurEffect(true)
            store.setNowPlayingTranslation(false)
            store.setLyricFuriganaEnabled(false)
            store.setLyricCleanRedundantRuby(false)
            store.setEmbeddedLyricsFirst(false)
            store.setLyricFilterCredits(true)
            store.setLandscapeVerticalCjkEnabled(false)
            assertEquals(LyricWeight.BLACK, store.settings.first().lyricWeight)
            store.resetLyricSettings()
            assertEquals(before, store.settings.first())
        } finally {
            job.cancelAndJoin()
            dir.deleteRecursively()
        }
    }
}
