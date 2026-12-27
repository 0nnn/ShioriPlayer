package com.asahi.shiori.playback

import android.content.Context
import com.asahi.shiori.data.repository.SettingsRepository
import com.asahi.shiori.data.scanner.AudioMetadataReader
import com.asahi.shiori.di.ApplicationScope
import com.asahi.shiori.di.IoDispatcher
import com.asahi.shiori.di.MainDispatcher
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.AudioQuality
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.lyrics.ai.AiApiConfig
import com.asahi.shiori.lyrics.ai.AiParsedTranslateResult
import com.asahi.shiori.lyrics.ai.AiTranslationCache
import com.asahi.shiori.lyrics.ai.AiTranslationService
import com.asahi.shiori.lyrics.bridge.ColorOsLyricBridge
import com.asahi.shiori.lyrics.bridge.LyriconBridge
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.lyrics.parser.RedundantRubyCleaner
import com.asahi.shiori.lyrics.repository.LyricRepository
import com.asahi.shiori.lyrics.ruby.RubyDictRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates per-track lyric loading, local-cache AI translation overlay, centralized Ruby
 * dictionary overlay, audio quality probing, and external lyric bridges on behalf of [PlaybackController].
 */
@Singleton
class PlaybackTrackLyricsCoordinator @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val lyricRepository: LyricRepository,
    private val audioMetadataReader: AudioMetadataReader,
    private val aiTranslationService: AiTranslationService,
    private val aiTranslationCache: AiTranslationCache,
    private val rubyDictRepository: RubyDictRepository,
    private val lyriconBridge: LyriconBridge,
    private val colorOsLyricBridge: ColorOsLyricBridge,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @param:MainDispatcher private val mainDispatcher: CoroutineDispatcher
) {
    val lyriconConnected: StateFlow<Boolean> get() = lyriconBridge.isConnected

    private var trackLoadJob: Job? = null
    private var autoTranslateJob: Job? = null
    private var rubyOverlayJob: Job? = null

    private var latestPublishedUri: String? = null
    private var latestPublishedLyrics: ParsedLyrics? = null

    private val autoTranslateAttemptedKeys: MutableSet<String> =
        Collections.synchronizedSet(HashSet())

    @Volatile
    private var activeAutoTranslateKey: String? = null

    fun initBridges(initialEnabled: Boolean, initialDisplayTranslation: Boolean) {
        lyriconBridge.init(
            context = context,
            initialEnabled = initialEnabled,
            initialDisplayTranslation = initialDisplayTranslation
        )
    }

    fun clearAutoTranslationAttempts() {
        autoTranslateAttemptedKeys.clear()
    }

    fun clearColorOsBridge() {
        colorOsLyricBridge.clear()
    }

    fun syncColorOsBridge(enabled: Boolean, track: Track?, lyrics: ParsedLyrics) {
        if (enabled && track != null && !lyrics.isEmpty) {
            colorOsLyricBridge.updateSong(track, lyrics)
        } else {
            colorOsLyricBridge.clear()
        }
    }

    fun updateLyriconSettings(
        enabled: Boolean,
        displayTranslation: Boolean,
        track: Track?,
        lyrics: ParsedLyrics,
        durationMs: Long,
        offsetPosMs: Long,
        isPlaying: Boolean
    ) {
        lyriconBridge.setEnabled(enabled)
        lyriconBridge.setDisplayTranslation(displayTranslation)
        if (enabled && track != null) {
            lyriconBridge.updateSong(
                track = track,
                lyrics = lyrics,
                durationMs = durationMs,
                positionMs = offsetPosMs,
                isPlaying = isPlaying
            )
        }
    }

    fun updateLyriconSong(
        track: Track,
        lyrics: ParsedLyrics,
        durationMs: Long,
        positionMs: Long,
        isPlaying: Boolean
    ) {
        lyriconBridge.updateSong(
            track = track,
            lyrics = lyrics,
            durationMs = durationMs,
            positionMs = positionMs,
            isPlaying = isPlaying
        )
    }

    fun updateLyriconPlaybackState(isPlaying: Boolean, offsetPosMs: Long) {
        lyriconBridge.updatePlaybackState(isPlaying, offsetPosMs)
    }

    fun updateLyriconPosition(offsetPosMs: Long) {
        lyriconBridge.updatePosition(offsetPosMs)
    }

    fun seekLyricon(offsetPosMs: Long) {
        lyriconBridge.seekTo(offsetPosMs)
    }

    fun sendLyriconDebugText(text: String) {
        val settings = settingsRepository.settings.value
        lyriconBridge.init(
            context = context,
            initialEnabled = settings.lyriconEnabled,
            initialDisplayTranslation = settings.lyriconDisplayTranslation
        )
        lyriconBridge.sendDebugText(text)
    }

    fun clearLyriconLyric() {
        lyriconBridge.clearLyric()
    }

    fun loadTrackExtras(
        track: Track,
        clearLyricCache: Boolean,
        exoSampleRateHz: Int,
        exoBitrateBps: Int,
        isDolby: Boolean,
        isCurrentTrack: (Track) -> Boolean,
        onPublish: (Track, ParsedLyrics, AudioQuality?) -> Unit
    ) {
        trackLoadJob?.cancel()
        rubyOverlayJob?.cancel()
        val initialSettings = settingsRepository.settings.value
        val expectedAutoPrefix = buildAutoTranslateTrackPrefix(track, initialSettings)
        if (clearLyricCache ||
            !initialSettings.aiAutoTranslateEnabled ||
            activeAutoTranslateKey?.startsWith(expectedAutoPrefix) != true
        ) {
            autoTranslateJob?.cancel()
            activeAutoTranslateKey = null
        }

        trackLoadJob = appScope.launch(ioDispatcher) {
            if (clearLyricCache) {
                lyricRepository.clearCache()
            }
            val settings = settingsRepository.settings.value
            val baseLyrics = lyricRepository.loadLyrics(
                track = track,
                embeddedFirst = settings.embeddedLyricsFirst,
                preferRuby = true,
                filterCredits = settings.lyricFilterCredits
            )
            val lyricsFingerprint = if (settings.aiAutoTranslateEnabled && !baseLyrics.isEmpty) {
                AiTranslationService.computeLyricsFingerprint(baseLyrics)
            } else {
                ""
            }
            val cachedTranslations = if (settings.aiAutoTranslateEnabled && !baseLyrics.isEmpty) {
                aiTranslationCache.get(track, settings.aiTargetLanguage, lyricsFingerprint)
            } else {
                null
            }
            val parsedLyrics = if (cachedTranslations != null) {
                aiTranslationService.applyCachedTranslations(baseLyrics, cachedTranslations)
            } else {
                baseLyrics
            }
            val rawQuality = audioMetadataReader.readAudioQuality(
                context = context,
                track = track,
                exoSampleRateHz = exoSampleRateHz,
                exoBitrateBps = exoBitrateBps
            )
            val quality = if (isDolby) rawQuality.copy(isDolby = true) else rawQuality

            val displayLyrics = if (settings.lyricCleanRedundantRuby) {
                RedundantRubyCleaner.clean(parsedLyrics)
            } else {
                parsedLyrics
            }

            withContext(mainDispatcher) {
                if (!isCurrentTrack(track)) return@withContext
                latestPublishedUri = track.uri.toString()
                latestPublishedLyrics = displayLyrics
                onPublish(track, displayLyrics, quality)
            }

            if (settings.onlineRubyDictEnabled && !parsedLyrics.isEmpty) {
                launchRubyDictOverlay(
                    track = track,
                    baseLyrics = parsedLyrics,
                    settings = settings,
                    isCurrentTrack = isCurrentTrack,
                    onPublish = onPublish
                )
            }

            if (settings.aiAutoTranslateEnabled &&
                settings.aiApiKey.isNotBlank() &&
                cachedTranslations == null &&
                hasUntranslatedLyricLines(parsedLyrics)
            ) {
                launchAutoTranslate(
                    track = track,
                    baseLyrics = parsedLyrics,
                    lyricsFingerprint = lyricsFingerprint,
                    isCurrentTrack = isCurrentTrack,
                    onPublish = onPublish
                )
            }
        }
    }

    private fun launchRubyDictOverlay(
        track: Track,
        baseLyrics: ParsedLyrics,
        settings: AppSettings,
        isCurrentTrack: (Track) -> Boolean,
        onPublish: (Track, ParsedLyrics, AudioQuality?) -> Unit
    ) {
        rubyOverlayJob?.cancel()
        rubyOverlayJob = appScope.launch(ioDispatcher) {
            val overlaid = rubyDictRepository.resolveOverlay(track, baseLyrics, settings) ?: return@launch
            val cleanedOverlaid = if (settings.lyricCleanRedundantRuby) {
                RedundantRubyCleaner.clean(overlaid)
            } else {
                overlaid
            }
            withContext(mainDispatcher) {
                if (!isCurrentTrack(track)) return@withContext
                val uri = track.uri.toString()
                val current = latestPublishedLyrics?.takeIf { latestPublishedUri == uri }
                val merged = if (current != null && current.lines.size == cleanedOverlaid.lines.size) {
                    ParsedLyrics.fromLines(
                        cleanedOverlaid.lines.mapIndexed { idx, newLine ->
                            val tr = current.lines[idx].translation
                            if (!tr.isNullOrBlank() && newLine.translation.isNullOrBlank()) {
                                newLine.copy(translation = tr)
                            } else {
                                newLine
                            }
                        }
                    )
                } else {
                    cleanedOverlaid
                }
                latestPublishedUri = uri
                latestPublishedLyrics = merged
                onPublish(track, merged, null)
            }
        }
    }

    private fun buildAutoTranslateTrackPrefix(track: Track, settings: AppSettings): String {
        return "${track.uri}|${settings.aiTargetLanguage.name}|${settings.aiModel}|"
    }

    private fun buildAutoTranslateKey(
        track: Track,
        settings: AppSettings,
        lyricsFingerprint: String
    ): String {
        return "${buildAutoTranslateTrackPrefix(track, settings)}$lyricsFingerprint"
    }

    private fun hasUntranslatedLyricLines(lyrics: ParsedLyrics): Boolean {
        if (lyrics.isEmpty) return false
        return lyrics.lines.any { line ->
            !line.isInterlude &&
                line.translation.isNullOrBlank() &&
                AiTranslationService.shouldRequestTranslation(line.plainText)
        }
    }

    private fun launchAutoTranslate(
        track: Track,
        baseLyrics: ParsedLyrics,
        lyricsFingerprint: String,
        isCurrentTrack: (Track) -> Boolean,
        onPublish: (Track, ParsedLyrics, AudioQuality?) -> Unit
    ) {
        val settings = settingsRepository.settings.value
        val attemptKey = buildAutoTranslateKey(track, settings, lyricsFingerprint)
        if (autoTranslateJob?.isActive == true && activeAutoTranslateKey == attemptKey) return
        if (!autoTranslateAttemptedKeys.add(attemptKey)) return

        autoTranslateJob?.cancel()
        activeAutoTranslateKey = attemptKey
        autoTranslateJob = appScope.launch(ioDispatcher) {
            try {
                val config = AiApiConfig(
                    baseUrl = settings.aiApiBaseUrl,
                    apiKey = settings.aiApiKey,
                    model = settings.aiModel
                )
                val result = aiTranslationService.translateParsedLyrics(
                    parsedLyrics = baseLyrics,
                    trackTitle = track.title,
                    trackArtist = track.artist,
                    config = config,
                    targetLanguage = settings.aiTargetLanguage
                )
                if (result is AiParsedTranslateResult.Success) {
                    aiTranslationCache.put(
                        track = track,
                        targetLanguage = settings.aiTargetLanguage,
                        fingerprint = lyricsFingerprint,
                        translationsByIndex = result.translationsByIndex
                    )
                    if (result.translationCount > 0) {
                        withContext(mainDispatcher) {
                            if (!isCurrentTrack(track)) return@withContext
                            val uri = track.uri.toString()
                            val current = latestPublishedLyrics?.takeIf { latestPublishedUri == uri }
                            val merged = if (current != null && current.lines.size == result.updatedLyrics.lines.size) {
                                ParsedLyrics.fromLines(
                                    current.lines.mapIndexed { idx, curLine ->
                                        val tr = result.updatedLyrics.lines[idx].translation
                                        if (!tr.isNullOrBlank()) curLine.copy(translation = tr) else curLine
                                    }
                                )
                            } else {
                                result.updatedLyrics
                            }
                            latestPublishedUri = uri
                            latestPublishedLyrics = merged
                            onPublish(track, merged, null)
                        }
                    }
                }
            } catch (ce: CancellationException) {
                autoTranslateAttemptedKeys.remove(attemptKey)
                throw ce
            } finally {
                if (activeAutoTranslateKey == attemptKey) {
                    activeAutoTranslateKey = null
                }
            }
        }
    }
}
