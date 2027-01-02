package com.asahi.shiori.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.asahi.shiori.data.datastore.SettingsDataStore
import com.asahi.shiori.domain.model.LyricWeight
import com.asahi.shiori.domain.port.CredentialSaveOutcome
import com.asahi.shiori.domain.port.CredentialStore
import com.asahi.shiori.domain.port.InMemorySessionCredentialStore
import com.asahi.shiori.lyrics.ai.AiApiConfig
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun legacyPlaintextAiKeyMigratesAndScrubsOnlyAfterVerifiedStore() = runBlocking {
        val dir = Files.createTempDirectory("shiori-credentials").toFile()
        val job = SupervisorJob()
        val aiKeyPref = stringPreferencesKey("exp_ai_api_key")
        val legacyKey = "sk-android-legacy-123"
        try {
            val sessionDs = PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.IO + job)
            ) { dir.resolve("settings_session.preferences_pb") }
            sessionDs.edit { it[aiKeyPref] = legacyKey }

            val sessionStore = SettingsDataStore(sessionDs, InMemorySessionCredentialStore())
            assertEquals(legacyKey, sessionStore.settings.first().aiApiKey)
            assertFalse(sessionStore.isCredentialPersistenceAvailable)
            assertEquals(legacyKey, sessionDs.data.first()[aiKeyPref])

            sessionStore.setAiConfig(AiApiConfig("https://example.invalid/v1", "sk-new-session", "m"))
            assertEquals("sk-new-session", sessionStore.settings.first().aiApiKey)
            assertNull(sessionDs.data.first()[aiKeyPref])

            val verifiedDs = PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.IO + job)
            ) { dir.resolve("settings_verified.preferences_pb") }
            verifiedDs.edit { it[aiKeyPref] = legacyKey }

            val backing = LinkedHashMap<String, String>()
            val verifiedVault = object : CredentialStore {
                override val isPersistentAvailable: Boolean = true
                override fun readSecret(key: String): String? = backing[key]
                override fun writeSecretVerified(key: String, value: String): CredentialSaveOutcome {
                    if (value.isEmpty()) backing.remove(key) else backing[key] = value
                    return if (readSecret(key) == value.ifEmpty { null }) {
                        CredentialSaveOutcome.PERSISTED_VERIFIED
                    } else {
                        CredentialSaveOutcome.SESSION_ONLY
                    }
                }
            }
            val verifiedStore = SettingsDataStore(verifiedDs, verifiedVault)
            assertEquals(legacyKey, verifiedStore.settings.first().aiApiKey)
            assertTrue(verifiedStore.isCredentialPersistenceAvailable)
            assertEquals(legacyKey, verifiedVault.readSecret(CredentialStore.KEY_AI_API_KEY))
            assertNull(verifiedDs.data.first()[aiKeyPref])
        } finally {
            job.cancelAndJoin()
            dir.deleteRecursively()
        }
    }
}
