package com.asahi.shiori.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class ThemeMode {
    AUTO, LIGHT, DARK;

    companion object {
        fun fromStored(value: String?): ThemeMode = entries.firstOrNull {
            it.name.equals(value, ignoreCase = true)
        } ?: AUTO
    }
}

@Serializable
enum class SongSortOrder {
    TITLE, DURATION, ARTIST, MODIFIED_DATE;

    companion object {
        fun fromStored(value: String?): SongSortOrder = entries.firstOrNull {
            it.name.equals(value, ignoreCase = true)
        } ?: TITLE
    }
}

@Serializable
enum class CodecMode {
    AUTO, FFMPEG, SYSTEM;

    companion object {
        fun fromStored(value: String?): CodecMode = entries.firstOrNull {
            it.name.equals(value, ignoreCase = true)
        } ?: AUTO
    }
}

@Serializable
enum class FluidQuality {
    LOW, BALANCED, HIGH, NATIVE;

    companion object {
        fun fromStored(value: String?): FluidQuality {
            val normalized = value?.trim()?.uppercase() ?: return NATIVE
            if (normalized == "PERFORMANCE") return LOW
            return entries.firstOrNull { it.name == normalized } ?: NATIVE
        }
    }
}

@Serializable
enum class LyricWeight {
    THIN, EXTRA_LIGHT, LIGHT, REGULAR, MEDIUM, SEMI_BOLD, BOLD, EXTRA_BOLD, BLACK;

    companion object {
        fun fromStored(value: String?): LyricWeight {
            val normalized = value?.replace("_", "")?.replace("-", "")?.replace(" ", "")?.uppercase()
                ?: return EXTRA_BOLD
            return entries.firstOrNull {
                it.name.replace("_", "") == normalized
            } ?: EXTRA_BOLD
        }
    }
}

@Serializable
enum class AiTargetLanguage(val promptName: String) {
    ZH_CN("简体中文"),
    ZH_TW("繁體中文"),
    EN("English"),
    JA("日本語");

    companion object {
        fun fromStored(value: String?): AiTargetLanguage = entries.firstOrNull {
            it.name.equals(value, ignoreCase = true)
        } ?: ZH_CN
    }
}

@Serializable
enum class ReplayGainMode {
    OFF, TRACK, ALBUM, AUTO;

    companion object {
        fun fromStored(value: String?): ReplayGainMode = entries.firstOrNull {
            it.name.equals(value, ignoreCase = true)
        } ?: OFF
    }
}

/**
 * Complete immutable snapshot of persistent user preferences stored in DataStore.
 * Runtime-only states (such as Lyricon connection status) are deliberately excluded.
 */
@Serializable
data class AppSettings(
    // UI & Theme
    val themeMode: ThemeMode = ThemeMode.AUTO,
    val screenCornerSet: Boolean = false,
    val screenCornerDp: Int = 30,
    val nowPlayingShowVolumeBar: Boolean = true,
    val nowPlayingBackgroundEffect: Boolean = false,
    val fullScreenStaticCover: Boolean = false,
    val barBlurEffect: Boolean = false,
    val hapticFeedback: Boolean = true,
    val uiScale: Float = 1.0f,

    // Library
    val refreshEveryTime: Boolean = false,
    val excludeUnderOneMinute: Boolean = true,
    val readEmbeddedCover: Boolean = false,
    val songSortOrder: SongSortOrder = SongSortOrder.TITLE,
    val sortDescending: Boolean = false,

    // Playback & History
    val searchResultNotAsPlaylist: Boolean = false,
    val listenHistoryEnabled: Boolean = true,
    val historyMinRatioPercent: Int = 50,
    val historyMinDurationSec: Int = 76,
    val fadePlayEnabled: Boolean = true,
    val crossfadeEnabled: Boolean = false,
    val crossfadeDurationSec: Int = 4,

    // Lyrics
    val nowPlayingTranslation: Boolean = true,
    val lyricFontSizeSp: Float = 30.5f,
    val lyricWeight: LyricWeight = LyricWeight.EXTRA_BOLD,
    val lyricLineBalance: Boolean = false,
    val lyricBlurEffect: Boolean = false,
    val lyricFuriganaEnabled: Boolean = true,
    val lyricCleanRedundantRuby: Boolean = true,
    val onlineRubyDictEnabled: Boolean = true,
    val rubyDictRepoUrl: String = com.asahi.shiori.lyrics.ruby.DEFAULT_RUBY_DICT_REPO_URL,
    val rubyDictApiUrl: String = "",
    val embeddedLyricsFirst: Boolean = true,
    val lyricFilterCredits: Boolean = false,
    val trackLyricOffsets: Map<String, Int> = emptyMap(),

    // Notifications
    val notificationEnableIcon: Boolean = true,
    val notificationSmallerIcon: Boolean = false,

    // Status bar / Lockscreen lyrics (Lyricon & ColorOS only)
    val lyriconEnabled: Boolean = false,
    val lyriconDisplayTranslation: Boolean = true,
    val colorOsLockscreenLyricEnabled: Boolean = false,

    // Audio / ExoPlayer & ReplayGain
    val audioAttributesEnabled: Boolean = true,
    val codecMode: CodecMode = CodecMode.AUTO,
    val hardwareAudioTrackPlaybackParams: Boolean = false,
    val audioFloatOutput: Boolean = false,
    val usbBitPerfectEnabled: Boolean = false,
    val replayGainMode: ReplayGainMode = ReplayGainMode.OFF,
    val replayGainPreampDb: Float = 0f,
    val replayGainFallbackGainDb: Float = 0f,
    val replayGainPreventClipping: Boolean = true,

    // Experimental - Fluid Shader
    val fluidShaderEnabled: Boolean = false,
    val fluidShaderQuality: FluidQuality = FluidQuality.NATIVE,
    val fluidShaderAudioScale: Boolean = true,
    val fluidShaderManualAdjust: Boolean = false,
    val fluidShaderBlurStrength: Float = 1.0f,
    val fluidShaderAnimSpeed: Float = 1.0f,
    val fluidShaderAudioResponse: Float = 1.0f,

    // Experimental - Vocal Attenuation
    val vocalSeparationEnabled: Boolean = true,
    val vocalSeparationActive: Boolean = false,
    val vocalSeparationStrength: Float = 0.85f,

    // Experimental - Audio Offload & Adaptive Refresh Rate
    val audioOffloadEnabled: Boolean = false,
    val adaptiveRefreshRateEnabled: Boolean = false,

    // Landscape Player & Vertical CJK Lyrics
    val landscapeVerticalLyricsEnabled: Boolean = true,
    val landscapeVerticalCjkEnabled: Boolean = true,
    val landscapePhoneImmersiveEnabled: Boolean = true,
    val landscapeImmersiveStatusInfoEnabled: Boolean = false,

    // Experimental - AI Lyric Translation (OpenAI-compatible API)
    val aiAutoTranslateEnabled: Boolean = false,
    val aiApiBaseUrl: String = "https://api.openai.com/v1",
    val aiApiKey: String = "",
    val aiModel: String = "gpt-4o-mini",
    val aiTargetLanguage: AiTargetLanguage = AiTargetLanguage.ZH_CN
) {
    fun effectiveLyricOffsetMs(trackUri: String?): Int {
        if (trackUri.isNullOrBlank()) return 0
        return trackLyricOffsets[trackUri] ?: 0
    }

    override fun toString(): String {
        val redactedKey = if (aiApiKey.isBlank()) "" else "<redacted>"
        return "AppSettings(" +
            "themeMode=$themeMode, uiScale=$uiScale, " +
            "excludeUnderOneMinute=$excludeUnderOneMinute, readEmbeddedCover=$readEmbeddedCover, " +
            "refreshEveryTime=$refreshEveryTime, songSortOrder=$songSortOrder, sortDescending=$sortDescending, " +
            "listenHistoryEnabled=$listenHistoryEnabled, " +
            "lyricFontSizeSp=$lyricFontSizeSp, lyricWeight=$lyricWeight, lyricLineBalance=$lyricLineBalance, " +
            "lyricBlurEffect=$lyricBlurEffect, lyricFuriganaEnabled=$lyricFuriganaEnabled, " +
            "nowPlayingTranslation=$nowPlayingTranslation, landscapeVerticalCjkEnabled=$landscapeVerticalCjkEnabled, " +
            "onlineRubyDictEnabled=$onlineRubyDictEnabled, " +
            "replayGainMode=$replayGainMode, replayGainPreampDb=$replayGainPreampDb, " +
            "aiAutoTranslateEnabled=$aiAutoTranslateEnabled, aiApiBaseUrl=$aiApiBaseUrl, " +
            "aiApiKey=$redactedKey, aiModel=$aiModel, aiTargetLanguage=$aiTargetLanguage, " +
            "offsetCount=${trackLyricOffsets.size})"
    }
}

@Serializable
data class PlaybackQueueEntry(
    val entryId: String,
    val trackUri: String,
    val resourceId: String? = null,
    val sourceNodeId: String? = null,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val durationMs: Long = 0L
)

@Serializable
data class PlaybackSessionSnapshot(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val sessionGeneration: Long = 0L,
    val entries: List<PlaybackQueueEntry> = emptyList(),
    val currentEntryId: String? = null,
    val positionMs: Long = 0L,
    val playOrderEntryIds: List<String> = emptyList(),
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = 0,
    val updatedAtMs: Long = 0L,
    val lastTrackUri: String? = null
) {
    val currentIndex: Int
        get() = currentEntryId?.let { id -> entries.indexOfFirst { it.entryId == id } } ?: -1

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}
