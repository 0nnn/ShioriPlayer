package com.asahi.shiori.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.asahi.shiori.domain.model.AiTargetLanguage
import com.asahi.shiori.lyrics.ai.AiApiConfig
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.CodecMode
import com.asahi.shiori.domain.model.FluidQuality
import com.asahi.shiori.domain.model.LyricWeight
import com.asahi.shiori.domain.model.PlaybackSessionSnapshot
import com.asahi.shiori.domain.model.ReplayGainMode
import com.asahi.shiori.domain.model.SongSortOrder
import com.asahi.shiori.domain.model.ThemeMode
import com.asahi.shiori.domain.port.CredentialSaveOutcome
import com.asahi.shiori.domain.port.CredentialStore
import com.asahi.shiori.domain.port.InMemorySessionCredentialStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsDataStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val credentialStore: CredentialStore
) {
    constructor(dataStore: DataStore<Preferences>) : this(
        dataStore = dataStore,
        credentialStore = InMemorySessionCredentialStore()
    )

    private val migrationMutex = Mutex()
    private val secretStateVersion = MutableStateFlow(0)
    private var unmigratedLegacyDiskKey: String? = null

    private val _credentialPersistenceAvailable = MutableStateFlow(credentialStore.isPersistentAvailable)
    val credentialPersistenceAvailable: StateFlow<Boolean> = _credentialPersistenceAvailable.asStateFlow()
    val isCredentialPersistenceAvailable: Boolean
        get() = _credentialPersistenceAvailable.value

    private object Keys {
        // UI & Theme
        val THEME_MODE = stringPreferencesKey("ui_theme_mode")
        val SCREEN_CORNER_SET = booleanPreferencesKey("ui_screen_corner_set")
        val SCREEN_CORNER_DP = intPreferencesKey("ui_screen_corner_dp")
        val NOW_PLAYING_SHOW_VOLUME_BAR = booleanPreferencesKey("ui_show_volume_bar")
        val NOW_PLAYING_BACKGROUND_EFFECT = booleanPreferencesKey("ui_background_effect")
        val FULL_SCREEN_STATIC_COVER = booleanPreferencesKey("ui_full_screen_static_cover")
        val BAR_BLUR_EFFECT = booleanPreferencesKey("ui_bar_blur_effect")
        val HAPTIC_FEEDBACK = booleanPreferencesKey("ui_haptic_feedback")
        val UI_SCALE = floatPreferencesKey("ui_scale")

        // Library
        val REFRESH_EVERY_TIME = booleanPreferencesKey("lib_refresh_every_time")
        val EXCLUDE_UNDER_ONE_MIN = booleanPreferencesKey("lib_exclude_under_one_minute")
        val READ_EMBEDDED_COVER = booleanPreferencesKey("lib_read_embedded_cover")
        val SONG_SORT_ORDER = stringPreferencesKey("lib_song_sort_order")
        val SORT_DESCENDING = booleanPreferencesKey("lib_sort_descending")

        // Playback & History
        val SEARCH_RESULT_NOT_AS_PLAYLIST = booleanPreferencesKey("play_search_not_as_playlist")
        val LISTEN_HISTORY_ENABLED = booleanPreferencesKey("play_history_enabled")
        val HISTORY_MIN_RATIO_PERCENT = intPreferencesKey("play_history_min_ratio_percent")
        val HISTORY_MIN_DURATION_SEC = intPreferencesKey("play_history_min_duration_sec")
        val FADE_PLAY_ENABLED = booleanPreferencesKey("audio_fade_play_enabled")
        val CROSSFADE_ENABLED = booleanPreferencesKey("audio_crossfade_enabled")
        val CROSSFADE_DURATION_SEC = intPreferencesKey("audio_crossfade_duration_sec")

        // Lyrics
        val NOW_PLAYING_TRANSLATION = booleanPreferencesKey("lyric_now_playing_translation")
        val LYRIC_FONT_SIZE_SP = floatPreferencesKey("lyric_font_size_sp")
        val LYRIC_WEIGHT = stringPreferencesKey("lyric_weight")
        val LYRIC_LINE_BALANCE = booleanPreferencesKey("lyric_line_balance")
        val LYRIC_BLUR_EFFECT = booleanPreferencesKey("lyric_blur_effect")
        val LYRIC_FURIGANA_ENABLED = booleanPreferencesKey("lyric_furigana_enabled")
        val LYRIC_CLEAN_REDUNDANT_RUBY = booleanPreferencesKey("lyric_clean_redundant_ruby")
        val ONLINE_RUBY_DICT_ENABLED = booleanPreferencesKey("lyric_online_ruby_dict_enabled")
        val RUBY_DICT_REPO_URL = stringPreferencesKey("lyric_ruby_dict_repo_url")
        val RUBY_DICT_API_URL = stringPreferencesKey("lyric_ruby_dict_api_url")
        val EMBEDDED_LYRICS_FIRST = booleanPreferencesKey("lyric_embedded_first")
        val LYRIC_FILTER_CREDITS = booleanPreferencesKey("lyric_filter_credits")
        val TRACK_LYRIC_OFFSETS_JSON = stringPreferencesKey("track_lyric_offsets_json")

        // Notifications
        val NOTIFICATION_ENABLE_ICON = booleanPreferencesKey("notif_enable_icon")
        val NOTIFICATION_SMALLER_ICON = booleanPreferencesKey("notif_smaller_icon")

        // Status bar & Lockscreen lyrics
        val LYRICON_ENABLED = booleanPreferencesKey("ext_lyricon_enabled")
        val LYRICON_DISPLAY_TRANSLATION = booleanPreferencesKey("ext_lyricon_display_translation")
        val COLOROS_LOCKSCREEN_LYRIC = booleanPreferencesKey("ext_coloros_lockscreen_lyric")

        // Audio / ExoPlayer & ReplayGain
        val AUDIO_ATTRIBUTES_ENABLED = booleanPreferencesKey("audio_attributes_enabled")
        val CODEC_MODE = stringPreferencesKey("audio_codec_mode")
        val HARDWARE_PLAYBACK_PARAMS = booleanPreferencesKey("audio_hardware_playback_params")
        val AUDIO_FLOAT_OUTPUT = booleanPreferencesKey("audio_float_output")
        val USB_BIT_PERFECT_ENABLED = booleanPreferencesKey("audio_usb_bit_perfect_enabled")
        val REPLAY_GAIN_MODE = stringPreferencesKey("audio_replay_gain_mode")
        val REPLAY_GAIN_PREAMP_DB = floatPreferencesKey("audio_replay_gain_preamp_db")
        val REPLAY_GAIN_FALLBACK_GAIN_DB = floatPreferencesKey("audio_replay_gain_fallback_gain_db")
        val REPLAY_GAIN_PREVENT_CLIPPING = booleanPreferencesKey("audio_replay_gain_prevent_clipping")

        // Experimental - Fluid Shader
        val FLUID_SHADER_ENABLED = booleanPreferencesKey("exp_fluid_shader_enabled")
        val FLUID_SHADER_QUALITY = stringPreferencesKey("exp_fluid_shader_quality")
        val FLUID_SHADER_AUDIO_SCALE = booleanPreferencesKey("exp_fluid_shader_audio_scale")
        val FLUID_SHADER_MANUAL_ADJUST = booleanPreferencesKey("exp_fluid_shader_manual_adjust")
        val FLUID_SHADER_BLUR_STRENGTH = floatPreferencesKey("exp_fluid_shader_blur_strength")
        val FLUID_SHADER_ANIM_SPEED = floatPreferencesKey("exp_fluid_shader_anim_speed")
        val FLUID_SHADER_AUDIO_RESPONSE = floatPreferencesKey("exp_fluid_shader_audio_response")

        // Experimental - Vocal Attenuation
        val VOCAL_SEPARATION_ENABLED = booleanPreferencesKey("exp_vocal_separation_enabled")
        val VOCAL_SEPARATION_ACTIVE = booleanPreferencesKey("exp_vocal_separation_active")
        val VOCAL_SEPARATION_STRENGTH = floatPreferencesKey("exp_vocal_separation_strength")

        // Experimental - Audio Offload & Adaptive Refresh Rate
        val AUDIO_OFFLOAD_ENABLED = booleanPreferencesKey("exp_audio_offload_enabled")
        val ADAPTIVE_REFRESH_RATE_ENABLED = booleanPreferencesKey("exp_adaptive_refresh_rate_enabled")

        // Experimental - Landscape Pure Gesture Player & Vertical CJK Lyrics
        val LANDSCAPE_VERTICAL_LYRICS_ENABLED = booleanPreferencesKey("exp_landscape_vertical_lyrics")
        val LANDSCAPE_VERTICAL_CJK_ENABLED = booleanPreferencesKey("exp_landscape_vertical_cjk")
        val LANDSCAPE_PHONE_IMMERSIVE_ENABLED = booleanPreferencesKey("exp_landscape_phone_immersive")
        val LANDSCAPE_IMMERSIVE_STATUS_INFO = booleanPreferencesKey("exp_landscape_immersive_status_info")

        // Experimental - AI Lyric Translation (OpenAI-compatible API)
        val AI_AUTO_TRANSLATE_ENABLED = booleanPreferencesKey("exp_ai_auto_translate_enabled")
        val AI_API_BASE_URL = stringPreferencesKey("exp_ai_api_base_url")
        val AI_API_KEY = stringPreferencesKey("exp_ai_api_key")
        val AI_MODEL = stringPreferencesKey("exp_ai_model")
        val AI_TARGET_LANGUAGE = stringPreferencesKey("exp_ai_target_language")

        // Session snapshot (deliberately no lastPositionMs: cold start always starts at 00:00)
        val SESSION_LAST_TRACK_URI = stringPreferencesKey("session_last_track_uri")
        val SESSION_SHUFFLE_ENABLED = booleanPreferencesKey("session_shuffle_enabled")
        val SESSION_REPEAT_MODE = intPreferencesKey("session_repeat_mode")
    }

    private val offsetsJson = Json { ignoreUnknownKeys = true }

    private fun decodeTrackOffsets(raw: String?): Map<String, Int> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching { offsetsJson.decodeFromString<Map<String, Int>>(raw) }.getOrDefault(emptyMap())
    }

    private val safeData: Flow<Preferences> = dataStore.data.catch { e ->
        if (e is IOException) emit(emptyPreferences()) else throw e
    }

    val settings: Flow<AppSettings> = combine(safeData, secretStateVersion) { p, _ ->
        val d = AppSettings()
        val legacyKey = p[Keys.AI_API_KEY].orEmpty()
        val effectiveApiKey = if (legacyKey.isNotBlank()) {
            migrationMutex.withLock {
                if (unmigratedLegacyDiskKey == legacyKey) {
                    return@withLock legacyKey
                }
                val outcome = credentialStore.writeSecretVerified(CredentialStore.KEY_AI_API_KEY, legacyKey)
                _credentialPersistenceAvailable.value = credentialStore.isPersistentAvailable
                if (outcome == CredentialSaveOutcome.PERSISTED_VERIFIED) {
                    unmigratedLegacyDiskKey = null
                    dataStore.edit { prefs ->
                        if (prefs[Keys.AI_API_KEY] == legacyKey) {
                            prefs.remove(Keys.AI_API_KEY)
                        }
                    }
                } else {
                    unmigratedLegacyDiskKey = legacyKey
                }
                legacyKey
            }
        } else {
            runCatching { credentialStore.readSecret(CredentialStore.KEY_AI_API_KEY) }.getOrNull().orEmpty()
        }
        AppSettings(
            themeMode = ThemeMode.fromStored(p[Keys.THEME_MODE]),
            screenCornerSet = p[Keys.SCREEN_CORNER_SET] ?: d.screenCornerSet,
            screenCornerDp = p[Keys.SCREEN_CORNER_DP] ?: d.screenCornerDp,
            nowPlayingShowVolumeBar = p[Keys.NOW_PLAYING_SHOW_VOLUME_BAR] ?: d.nowPlayingShowVolumeBar,
            nowPlayingBackgroundEffect = p[Keys.NOW_PLAYING_BACKGROUND_EFFECT] ?: d.nowPlayingBackgroundEffect,
            fullScreenStaticCover = p[Keys.FULL_SCREEN_STATIC_COVER] ?: d.fullScreenStaticCover,
            barBlurEffect = p[Keys.BAR_BLUR_EFFECT] ?: d.barBlurEffect,
            hapticFeedback = p[Keys.HAPTIC_FEEDBACK] ?: d.hapticFeedback,
            uiScale = p[Keys.UI_SCALE] ?: d.uiScale,

            refreshEveryTime = p[Keys.REFRESH_EVERY_TIME] ?: d.refreshEveryTime,
            excludeUnderOneMinute = p[Keys.EXCLUDE_UNDER_ONE_MIN] ?: d.excludeUnderOneMinute,
            readEmbeddedCover = p[Keys.READ_EMBEDDED_COVER] ?: d.readEmbeddedCover,
            songSortOrder = SongSortOrder.fromStored(p[Keys.SONG_SORT_ORDER]),
            sortDescending = p[Keys.SORT_DESCENDING] ?: d.sortDescending,

            searchResultNotAsPlaylist = p[Keys.SEARCH_RESULT_NOT_AS_PLAYLIST] ?: d.searchResultNotAsPlaylist,
            listenHistoryEnabled = p[Keys.LISTEN_HISTORY_ENABLED] ?: d.listenHistoryEnabled,
            historyMinRatioPercent = p[Keys.HISTORY_MIN_RATIO_PERCENT] ?: d.historyMinRatioPercent,
            historyMinDurationSec = p[Keys.HISTORY_MIN_DURATION_SEC] ?: d.historyMinDurationSec,
            fadePlayEnabled = p[Keys.FADE_PLAY_ENABLED] ?: d.fadePlayEnabled,
            crossfadeEnabled = p[Keys.CROSSFADE_ENABLED] ?: d.crossfadeEnabled,
            crossfadeDurationSec = p[Keys.CROSSFADE_DURATION_SEC] ?: d.crossfadeDurationSec,

            nowPlayingTranslation = p[Keys.NOW_PLAYING_TRANSLATION] ?: d.nowPlayingTranslation,
            lyricFontSizeSp = p[Keys.LYRIC_FONT_SIZE_SP] ?: d.lyricFontSizeSp,
            lyricWeight = LyricWeight.fromStored(p[Keys.LYRIC_WEIGHT]),
            lyricLineBalance = p[Keys.LYRIC_LINE_BALANCE] ?: d.lyricLineBalance,
            lyricBlurEffect = p[Keys.LYRIC_BLUR_EFFECT] ?: d.lyricBlurEffect,
            lyricFuriganaEnabled = p[Keys.LYRIC_FURIGANA_ENABLED] ?: d.lyricFuriganaEnabled,
            lyricCleanRedundantRuby = p[Keys.LYRIC_CLEAN_REDUNDANT_RUBY] ?: d.lyricCleanRedundantRuby,
            onlineRubyDictEnabled = p[Keys.ONLINE_RUBY_DICT_ENABLED] ?: d.onlineRubyDictEnabled,
            rubyDictRepoUrl = p[Keys.RUBY_DICT_REPO_URL] ?: d.rubyDictRepoUrl,
            rubyDictApiUrl = p[Keys.RUBY_DICT_API_URL] ?: d.rubyDictApiUrl,
            embeddedLyricsFirst = p[Keys.EMBEDDED_LYRICS_FIRST] ?: d.embeddedLyricsFirst,
            lyricFilterCredits = p[Keys.LYRIC_FILTER_CREDITS] ?: d.lyricFilterCredits,
            trackLyricOffsets = decodeTrackOffsets(p[Keys.TRACK_LYRIC_OFFSETS_JSON]),

            notificationEnableIcon = p[Keys.NOTIFICATION_ENABLE_ICON] ?: d.notificationEnableIcon,
            notificationSmallerIcon = p[Keys.NOTIFICATION_SMALLER_ICON] ?: d.notificationSmallerIcon,

            lyriconEnabled = p[Keys.LYRICON_ENABLED] ?: d.lyriconEnabled,
            lyriconDisplayTranslation = p[Keys.LYRICON_DISPLAY_TRANSLATION] ?: d.lyriconDisplayTranslation,
            colorOsLockscreenLyricEnabled = p[Keys.COLOROS_LOCKSCREEN_LYRIC] ?: d.colorOsLockscreenLyricEnabled,

            audioAttributesEnabled = p[Keys.AUDIO_ATTRIBUTES_ENABLED] ?: d.audioAttributesEnabled,
            codecMode = CodecMode.fromStored(p[Keys.CODEC_MODE]),
            hardwareAudioTrackPlaybackParams = p[Keys.HARDWARE_PLAYBACK_PARAMS] ?: d.hardwareAudioTrackPlaybackParams,
            audioFloatOutput = p[Keys.AUDIO_FLOAT_OUTPUT] ?: d.audioFloatOutput,
            usbBitPerfectEnabled = p[Keys.USB_BIT_PERFECT_ENABLED] ?: d.usbBitPerfectEnabled,
            replayGainMode = ReplayGainMode.fromStored(p[Keys.REPLAY_GAIN_MODE]),
            replayGainPreampDb = p[Keys.REPLAY_GAIN_PREAMP_DB] ?: d.replayGainPreampDb,
            replayGainFallbackGainDb = p[Keys.REPLAY_GAIN_FALLBACK_GAIN_DB] ?: d.replayGainFallbackGainDb,
            replayGainPreventClipping = p[Keys.REPLAY_GAIN_PREVENT_CLIPPING] ?: d.replayGainPreventClipping,

            fluidShaderEnabled = p[Keys.FLUID_SHADER_ENABLED] ?: d.fluidShaderEnabled,
            fluidShaderQuality = FluidQuality.fromStored(p[Keys.FLUID_SHADER_QUALITY]),
            fluidShaderAudioScale = p[Keys.FLUID_SHADER_AUDIO_SCALE] ?: d.fluidShaderAudioScale,
            fluidShaderManualAdjust = p[Keys.FLUID_SHADER_MANUAL_ADJUST] ?: d.fluidShaderManualAdjust,
            fluidShaderBlurStrength = p[Keys.FLUID_SHADER_BLUR_STRENGTH] ?: d.fluidShaderBlurStrength,
            fluidShaderAnimSpeed = p[Keys.FLUID_SHADER_ANIM_SPEED] ?: d.fluidShaderAnimSpeed,
            fluidShaderAudioResponse = p[Keys.FLUID_SHADER_AUDIO_RESPONSE] ?: d.fluidShaderAudioResponse,

            vocalSeparationEnabled = p[Keys.VOCAL_SEPARATION_ENABLED] ?: d.vocalSeparationEnabled,
            vocalSeparationActive = p[Keys.VOCAL_SEPARATION_ACTIVE] ?: d.vocalSeparationActive,
            vocalSeparationStrength = p[Keys.VOCAL_SEPARATION_STRENGTH] ?: d.vocalSeparationStrength,
            audioOffloadEnabled = p[Keys.AUDIO_OFFLOAD_ENABLED] ?: d.audioOffloadEnabled,
            adaptiveRefreshRateEnabled = p[Keys.ADAPTIVE_REFRESH_RATE_ENABLED] ?: d.adaptiveRefreshRateEnabled,
            landscapeVerticalLyricsEnabled = p[Keys.LANDSCAPE_VERTICAL_LYRICS_ENABLED] ?: d.landscapeVerticalLyricsEnabled,
            landscapeVerticalCjkEnabled = p[Keys.LANDSCAPE_VERTICAL_CJK_ENABLED] ?: d.landscapeVerticalCjkEnabled,
            landscapePhoneImmersiveEnabled = p[Keys.LANDSCAPE_PHONE_IMMERSIVE_ENABLED] ?: d.landscapePhoneImmersiveEnabled,
            landscapeImmersiveStatusInfoEnabled = p[Keys.LANDSCAPE_IMMERSIVE_STATUS_INFO] ?: d.landscapeImmersiveStatusInfoEnabled,
            aiAutoTranslateEnabled = p[Keys.AI_AUTO_TRANSLATE_ENABLED] ?: d.aiAutoTranslateEnabled,
            aiApiBaseUrl = p[Keys.AI_API_BASE_URL] ?: d.aiApiBaseUrl,
            aiApiKey = effectiveApiKey,
            aiModel = p[Keys.AI_MODEL] ?: d.aiModel,
            aiTargetLanguage = AiTargetLanguage.fromStored(p[Keys.AI_TARGET_LANGUAGE])
        )
    }

    val playbackSnapshot: Flow<PlaybackSessionSnapshot> = safeData.map { p ->
        PlaybackSessionSnapshot(
            lastTrackUri = p[Keys.SESSION_LAST_TRACK_URI],
            shuffleEnabled = p[Keys.SESSION_SHUFFLE_ENABLED] ?: false,
            repeatMode = p[Keys.SESSION_REPEAT_MODE] ?: 0
        )
    }

    suspend fun updatePlaybackSnapshot(lastTrackUri: String?, shuffleEnabled: Boolean, repeatMode: Int) {
        dataStore.edit { p ->
            if (lastTrackUri != null) {
                p[Keys.SESSION_LAST_TRACK_URI] = lastTrackUri
            } else {
                p.remove(Keys.SESSION_LAST_TRACK_URI)
            }
            p[Keys.SESSION_SHUFFLE_ENABLED] = shuffleEnabled
            p[Keys.SESSION_REPEAT_MODE] = repeatMode
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) { dataStore.edit { it[Keys.THEME_MODE] = mode.name } }
    suspend fun setScreenCornerSet(set: Boolean) { dataStore.edit { it[Keys.SCREEN_CORNER_SET] = set } }
    suspend fun setScreenCornerDp(dp: Int) { dataStore.edit { it[Keys.SCREEN_CORNER_DP] = dp } }
    suspend fun setShowVolumeBar(v: Boolean) { dataStore.edit { it[Keys.NOW_PLAYING_SHOW_VOLUME_BAR] = v } }
    suspend fun setBackgroundEffect(v: Boolean) { dataStore.edit { it[Keys.NOW_PLAYING_BACKGROUND_EFFECT] = v } }
    suspend fun setFullScreenStaticCover(v: Boolean) { dataStore.edit { it[Keys.FULL_SCREEN_STATIC_COVER] = v } }
    suspend fun setBarBlurEffect(v: Boolean) { dataStore.edit { it[Keys.BAR_BLUR_EFFECT] = v } }
    suspend fun setHapticFeedback(v: Boolean) { dataStore.edit { it[Keys.HAPTIC_FEEDBACK] = v } }
    suspend fun setUiScale(v: Float) { dataStore.edit { it[Keys.UI_SCALE] = v } }

    suspend fun setRefreshEveryTime(v: Boolean) { dataStore.edit { it[Keys.REFRESH_EVERY_TIME] = v } }
    suspend fun setExcludeUnderOneMinute(v: Boolean) { dataStore.edit { it[Keys.EXCLUDE_UNDER_ONE_MIN] = v } }
    suspend fun setReadEmbeddedCover(v: Boolean) { dataStore.edit { it[Keys.READ_EMBEDDED_COVER] = v } }
    suspend fun setSongSortOrder(order: SongSortOrder) { dataStore.edit { it[Keys.SONG_SORT_ORDER] = order.name } }
    suspend fun setSortDescending(desc: Boolean) { dataStore.edit { it[Keys.SORT_DESCENDING] = desc } }

    suspend fun setSearchResultNotAsPlaylist(v: Boolean) { dataStore.edit { it[Keys.SEARCH_RESULT_NOT_AS_PLAYLIST] = v } }
    suspend fun setListenHistoryEnabled(v: Boolean) { dataStore.edit { it[Keys.LISTEN_HISTORY_ENABLED] = v } }
    suspend fun setHistoryMinRatioPercent(v: Int) { dataStore.edit { it[Keys.HISTORY_MIN_RATIO_PERCENT] = v } }
    suspend fun setHistoryMinDurationSec(v: Int) { dataStore.edit { it[Keys.HISTORY_MIN_DURATION_SEC] = v } }
    suspend fun setFadePlayEnabled(v: Boolean) { dataStore.edit { it[Keys.FADE_PLAY_ENABLED] = v } }
    suspend fun setCrossfadeEnabled(v: Boolean) { dataStore.edit { it[Keys.CROSSFADE_ENABLED] = v } }
    suspend fun setCrossfadeDurationSec(v: Int) { dataStore.edit { it[Keys.CROSSFADE_DURATION_SEC] = v } }

    suspend fun setNowPlayingTranslation(v: Boolean) { dataStore.edit { it[Keys.NOW_PLAYING_TRANSLATION] = v } }
    suspend fun resetLyricSettings() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.LYRIC_FONT_SIZE_SP)
            prefs.remove(Keys.LYRIC_WEIGHT)
            prefs.remove(Keys.LYRIC_LINE_BALANCE)
            prefs.remove(Keys.LYRIC_BLUR_EFFECT)
            prefs.remove(Keys.NOW_PLAYING_TRANSLATION)
            prefs.remove(Keys.LYRIC_FURIGANA_ENABLED)
            prefs.remove(Keys.LYRIC_CLEAN_REDUNDANT_RUBY)
            prefs.remove(Keys.EMBEDDED_LYRICS_FIRST)
            prefs.remove(Keys.LYRIC_FILTER_CREDITS)
            prefs.remove(Keys.LANDSCAPE_VERTICAL_CJK_ENABLED)
        }
    }

    suspend fun setLyricFontSizeSp(v: Float) { dataStore.edit { it[Keys.LYRIC_FONT_SIZE_SP] = v } }
    suspend fun setLyricWeight(w: LyricWeight) { dataStore.edit { it[Keys.LYRIC_WEIGHT] = w.name } }
    suspend fun setLyricLineBalance(v: Boolean) { dataStore.edit { it[Keys.LYRIC_LINE_BALANCE] = v } }
    suspend fun setLyricBlurEffect(v: Boolean) { dataStore.edit { it[Keys.LYRIC_BLUR_EFFECT] = v } }
    suspend fun setLyricFuriganaEnabled(v: Boolean) { dataStore.edit { it[Keys.LYRIC_FURIGANA_ENABLED] = v } }
    suspend fun setLyricCleanRedundantRuby(v: Boolean) { dataStore.edit { it[Keys.LYRIC_CLEAN_REDUNDANT_RUBY] = v } }
    suspend fun setOnlineRubyDictEnabled(v: Boolean) { dataStore.edit { it[Keys.ONLINE_RUBY_DICT_ENABLED] = v } }
    suspend fun setRubySource(repo: String, api: String) {
        dataStore.edit {
            it[Keys.RUBY_DICT_REPO_URL] = repo
            it[Keys.RUBY_DICT_API_URL] = api
        }
    }
    suspend fun setEmbeddedLyricsFirst(v: Boolean) { dataStore.edit { it[Keys.EMBEDDED_LYRICS_FIRST] = v } }
    suspend fun setLyricFilterCredits(v: Boolean) { dataStore.edit { it[Keys.LYRIC_FILTER_CREDITS] = v } }
    suspend fun setTrackLyricOffsetMs(trackUri: String, offsetMs: Int) {
        if (trackUri.isBlank()) return
        val clamped = offsetMs.coerceIn(-5000, 5000)
        dataStore.edit { prefs ->
            val map = decodeTrackOffsets(prefs[Keys.TRACK_LYRIC_OFFSETS_JSON]).toMutableMap()
            if (clamped == 0) {
                map.remove(trackUri)
            } else {
                map[trackUri] = clamped
            }
            if (map.isEmpty()) {
                prefs.remove(Keys.TRACK_LYRIC_OFFSETS_JSON)
            } else {
                prefs[Keys.TRACK_LYRIC_OFFSETS_JSON] = offsetsJson.encodeToString(map)
            }
        }
    }
    suspend fun adjustTrackLyricOffsetMs(trackUri: String, deltaMs: Int): Int {
        if (trackUri.isBlank()) return 0
        var updated = 0
        dataStore.edit { prefs ->
            val map = decodeTrackOffsets(prefs[Keys.TRACK_LYRIC_OFFSETS_JSON]).toMutableMap()
            val current = map[trackUri] ?: 0
            updated = (current + deltaMs).coerceIn(-5000, 5000)
            if (updated == 0) {
                map.remove(trackUri)
            } else {
                map[trackUri] = updated
            }
            if (map.isEmpty()) {
                prefs.remove(Keys.TRACK_LYRIC_OFFSETS_JSON)
            } else {
                prefs[Keys.TRACK_LYRIC_OFFSETS_JSON] = offsetsJson.encodeToString(map)
            }
        }
        return updated
    }

    suspend fun setNotificationEnableIcon(v: Boolean) { dataStore.edit { it[Keys.NOTIFICATION_ENABLE_ICON] = v } }
    suspend fun setNotificationSmallerIcon(v: Boolean) { dataStore.edit { it[Keys.NOTIFICATION_SMALLER_ICON] = v } }

    suspend fun setLyriconEnabled(v: Boolean) { dataStore.edit { it[Keys.LYRICON_ENABLED] = v } }
    suspend fun setLyriconDisplayTranslation(v: Boolean) { dataStore.edit { it[Keys.LYRICON_DISPLAY_TRANSLATION] = v } }
    suspend fun setColorOsLockscreenLyricEnabled(v: Boolean) { dataStore.edit { it[Keys.COLOROS_LOCKSCREEN_LYRIC] = v } }

    suspend fun setAudioAttributesEnabled(v: Boolean) { dataStore.edit { it[Keys.AUDIO_ATTRIBUTES_ENABLED] = v } }
    suspend fun setCodecMode(mode: CodecMode) { dataStore.edit { it[Keys.CODEC_MODE] = mode.name } }
    suspend fun setHardwareAudioTrackPlaybackParams(v: Boolean) { dataStore.edit { it[Keys.HARDWARE_PLAYBACK_PARAMS] = v } }
    suspend fun setAudioFloatOutput(v: Boolean) { dataStore.edit { it[Keys.AUDIO_FLOAT_OUTPUT] = v } }
    suspend fun setUsbBitPerfectEnabled(v: Boolean) { dataStore.edit { it[Keys.USB_BIT_PERFECT_ENABLED] = v } }
    suspend fun setReplayGainMode(mode: ReplayGainMode) { dataStore.edit { it[Keys.REPLAY_GAIN_MODE] = mode.name } }
    suspend fun setReplayGainPreampDb(v: Float) { dataStore.edit { it[Keys.REPLAY_GAIN_PREAMP_DB] = v } }
    suspend fun setReplayGainFallbackGainDb(v: Float) { dataStore.edit { it[Keys.REPLAY_GAIN_FALLBACK_GAIN_DB] = v } }
    suspend fun setReplayGainPreventClipping(v: Boolean) { dataStore.edit { it[Keys.REPLAY_GAIN_PREVENT_CLIPPING] = v } }

    suspend fun setFluidShaderEnabled(v: Boolean) { dataStore.edit { it[Keys.FLUID_SHADER_ENABLED] = v } }
    suspend fun setFluidShaderQuality(q: FluidQuality) { dataStore.edit { it[Keys.FLUID_SHADER_QUALITY] = q.name } }
    suspend fun setFluidShaderAudioScale(v: Boolean) { dataStore.edit { it[Keys.FLUID_SHADER_AUDIO_SCALE] = v } }
    suspend fun setFluidShaderManualAdjust(v: Boolean) { dataStore.edit { it[Keys.FLUID_SHADER_MANUAL_ADJUST] = v } }
    suspend fun setFluidShaderBlurStrength(v: Float) { dataStore.edit { it[Keys.FLUID_SHADER_BLUR_STRENGTH] = v } }
    suspend fun setFluidShaderAnimSpeed(v: Float) { dataStore.edit { it[Keys.FLUID_SHADER_ANIM_SPEED] = v } }
    suspend fun setFluidShaderAudioResponse(v: Float) { dataStore.edit { it[Keys.FLUID_SHADER_AUDIO_RESPONSE] = v } }

    suspend fun setVocalSeparationEnabled(v: Boolean) { dataStore.edit { it[Keys.VOCAL_SEPARATION_ENABLED] = v } }
    suspend fun setVocalSeparationActive(v: Boolean) { dataStore.edit { it[Keys.VOCAL_SEPARATION_ACTIVE] = v } }
    suspend fun setVocalSeparationStrength(v: Float) { dataStore.edit { it[Keys.VOCAL_SEPARATION_STRENGTH] = v } }
    suspend fun setAudioOffloadEnabled(v: Boolean) { dataStore.edit { it[Keys.AUDIO_OFFLOAD_ENABLED] = v } }
    suspend fun setAdaptiveRefreshRateEnabled(v: Boolean) { dataStore.edit { it[Keys.ADAPTIVE_REFRESH_RATE_ENABLED] = v } }
    suspend fun setLandscapeVerticalLyricsEnabled(v: Boolean) { dataStore.edit { it[Keys.LANDSCAPE_VERTICAL_LYRICS_ENABLED] = v } }
    suspend fun setLandscapeVerticalCjkEnabled(v: Boolean) { dataStore.edit { it[Keys.LANDSCAPE_VERTICAL_CJK_ENABLED] = v } }
    suspend fun setLandscapePhoneImmersiveEnabled(v: Boolean) { dataStore.edit { it[Keys.LANDSCAPE_PHONE_IMMERSIVE_ENABLED] = v } }
    suspend fun setLandscapeImmersiveStatusInfoEnabled(v: Boolean) { dataStore.edit { it[Keys.LANDSCAPE_IMMERSIVE_STATUS_INFO] = v } }
    suspend fun setAiAutoTranslateEnabled(v: Boolean) { dataStore.edit { it[Keys.AI_AUTO_TRANSLATE_ENABLED] = v } }
    suspend fun setAiConfig(config: AiApiConfig) {
        migrationMutex.withLock {
            credentialStore.writeSecretVerified(CredentialStore.KEY_AI_API_KEY, config.apiKey)
            _credentialPersistenceAvailable.value = credentialStore.isPersistentAvailable
            unmigratedLegacyDiskKey = null
            dataStore.edit {
                it[Keys.AI_API_BASE_URL] = config.baseUrl
                it[Keys.AI_MODEL] = config.model
                it.remove(Keys.AI_API_KEY)
            }
            secretStateVersion.value += 1
        }
    }
    suspend fun setAiTargetLanguage(lang: AiTargetLanguage) { dataStore.edit { it[Keys.AI_TARGET_LANGUAGE] = lang.name } }
}
