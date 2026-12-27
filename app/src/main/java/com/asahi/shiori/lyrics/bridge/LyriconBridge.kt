package com.asahi.shiori.lyrics.bridge

import android.content.Context
import com.asahi.shiori.R
import com.asahi.shiori.domain.model.DisplayDefaults
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.lyrics.model.LyricAlignment
import com.asahi.shiori.lyrics.model.ParsedLyrics
import io.github.proify.lyricon.lyric.model.LyricWord
import io.github.proify.lyricon.lyric.model.RichLyricLine
import io.github.proify.lyricon.lyric.model.Song
import io.github.proify.lyricon.provider.LyriconFactory
import io.github.proify.lyricon.provider.LyriconProvider
import io.github.proify.lyricon.provider.ProviderLogo
import io.github.proify.lyricon.provider.service.addConnectionListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Injectable bridge to tomakino/lyricon Provider SDK.
 * Consumes strongly-typed [ParsedLyrics] directly (zero re-parsing).
 * Exposes runtime connection state via [isConnected] without polluting DataStore.
 */
@Singleton
class LyriconBridge @Inject constructor() {

    private var provider: LyriconProvider? = null
    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    @Volatile
    private var isRegistered: Boolean = false
    @Volatile
    private var enabled: Boolean = false
    @Volatile
    private var displayTranslation: Boolean = true

    private var cachedSong: Song? = null
    private var cachedIsPlaying: Boolean = false
    private var cachedPositionMs: Long = 0L

    fun init(context: Context, initialEnabled: Boolean, initialDisplayTranslation: Boolean) {
        enabled = initialEnabled
        displayTranslation = initialDisplayTranslation

        if (provider != null) {
            if (enabled && !isRegistered) registerProvider()
            return
        }

        val appContext = context.applicationContext
        val logo = runCatching {
            ProviderLogo.fromDrawable(appContext, R.drawable.shiori_icon_notification)
        }.getOrNull()

        val created = runCatching {
            LyriconFactory.createProvider(
                context = appContext,
                providerPackageName = appContext.packageName,
                playerPackageName = appContext.packageName,
                logo = logo
            )
        }.getOrNull() ?: return

        created.service.addConnectionListener {
            onConnected {
                _isConnected.value = true
                pushCachedState()
            }
            onReconnected {
                _isConnected.value = true
                pushCachedState()
            }
            onDisconnected {
                _isConnected.value = false
            }
            onConnectTimeout {
                _isConnected.value = false
            }
        }

        provider = created
        if (enabled) registerProvider()
    }

    fun setEnabled(newEnabled: Boolean) {
        enabled = newEnabled
        if (newEnabled) {
            registerProvider()
            pushCachedState()
        } else {
            runCatching {
                provider?.player?.setPlaybackState(false)
                provider?.player?.sendText("")
                provider?.unregister()
            }
            isRegistered = false
            _isConnected.value = false
        }
    }

    fun setDisplayTranslation(showTranslation: Boolean) {
        displayTranslation = showTranslation
        if (enabled) {
            runCatching {
                provider?.player?.setDisplayTranslation(showTranslation)
            }
        }
    }

    fun updateSong(
        track: Track?,
        lyrics: ParsedLyrics,
        durationMs: Long,
        positionMs: Long,
        isPlaying: Boolean
    ) {
        if (track == null) return
        val resolvedDuration = when {
            durationMs > 0L -> durationMs
            track.durationMs > 0L -> track.durationMs
            else -> 0L
        }
        cachedSong = buildLyriconSong(
            songId = track.id.ifBlank { track.uri.toString() },
            title = track.title.ifBlank { DisplayDefaults.UNKNOWN_TITLE },
            artist = track.artist.ifBlank { DisplayDefaults.UNKNOWN_ARTIST },
            lyrics = lyrics,
            durationMs = resolvedDuration
        )
        cachedPositionMs = positionMs.coerceAtLeast(0L)
        cachedIsPlaying = isPlaying

        if (!enabled) return
        ensureRegistered()
        pushCachedState()
    }

    fun updatePlaybackState(isPlaying: Boolean, positionMs: Long) {
        cachedIsPlaying = isPlaying
        cachedPositionMs = positionMs.coerceAtLeast(0L)
        if (!enabled) return
        ensureRegistered()
        runCatching {
            provider?.player?.let { player ->
                player.setPosition(cachedPositionMs)
                player.setPlaybackState(isPlaying)
            }
        }
    }

    fun updatePosition(positionMs: Long) {
        val safePos = positionMs.coerceAtLeast(0L)
        cachedPositionMs = safePos
        if (!enabled || !_isConnected.value) return
        runCatching {
            provider?.player?.setPosition(safePos)
        }
    }

    fun seekTo(positionMs: Long) {
        val safePos = positionMs.coerceAtLeast(0L)
        cachedPositionMs = safePos
        if (!enabled || !_isConnected.value) return
        runCatching {
            provider?.player?.seekTo(safePos)
        }
    }

    fun sendDebugText(text: String) {
        if (!enabled) return
        ensureRegistered()
        runCatching {
            provider?.player?.setPlaybackState(true)
            provider?.player?.sendText(text)
        }
    }

    fun clearLyric() {
        runCatching {
            provider?.player?.sendText("")
            provider?.player?.setPlaybackState(false)
        }
    }

    fun destroy() {
        runCatching {
            provider?.player?.setPlaybackState(false)
            provider?.destroy()
        }
        provider = null
        _isConnected.value = false
        isRegistered = false
    }

    private fun registerProvider() {
        val current = provider ?: return
        if (isRegistered) return
        runCatching {
            current.register()
            isRegistered = true
        }
    }

    private fun ensureRegistered() {
        if (!isRegistered && enabled) registerProvider()
    }

    private fun pushCachedState() {
        val current = provider ?: return
        if (!enabled) return
        runCatching {
            val player = current.player
            player.setDisplayTranslation(displayTranslation)
            cachedSong?.let { player.setSong(it) }
            player.setPosition(cachedPositionMs)
            player.setPlaybackState(cachedIsPlaying)
        }
    }

    internal fun buildLyriconSong(
        songId: String,
        title: String,
        artist: String,
        lyrics: ParsedLyrics,
        durationMs: Long
    ): Song {
        val richLines = ArrayList<RichLyricLine>(lyrics.lines.size)

        for (index in lyrics.lines.indices) {
            val line = lyrics.lines[index]
            if (line.isInterlude) continue
            val plainText = line.plainText.trim()
            if (plainText.isEmpty()) continue

            val nextBeginMs = lyrics.lines
                .drop(index + 1)
                .firstOrNull { !it.isInterlude && it.plainText.isNotBlank() }
                ?.startMs

            val words: List<LyricWord>? = if (line.isWordTimed && line.words.isNotEmpty()) {
                line.words.map { w ->
                    LyricWord(
                        begin = w.startMs,
                        end = w.endMs,
                        duration = (w.endMs - w.startMs).coerceAtLeast(0L),
                        text = w.text
                    )
                }
            } else {
                null
            }

            val endMs = when {
                !words.isNullOrEmpty() -> words.last().end
                nextBeginMs != null && nextBeginMs >= line.startMs -> nextBeginMs
                durationMs > line.startMs -> durationMs
                else -> line.endMs.coerceAtLeast(line.startMs)
            }

            richLines.add(
                RichLyricLine(
                    begin = line.startMs,
                    end = endMs,
                    duration = (endMs - line.startMs).coerceAtLeast(0L),
                    isAlignedRight = line.alignment == LyricAlignment.RIGHT,
                    text = plainText,
                    words = words,
                    translation = line.translation?.takeIf { it.isNotBlank() }
                ).normalize()
            )
        }

        return Song(
            id = songId,
            name = title.ifBlank { DisplayDefaults.UNKNOWN_TITLE },
            artist = artist.ifBlank { DisplayDefaults.UNKNOWN_ARTIST },
            duration = durationMs.coerceAtLeast(0L),
            lyrics = richLines
        ).normalize()
    }
}
