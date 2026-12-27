package com.asahi.shiori.lyrics.repository

import android.content.Context
import android.util.LruCache
import com.asahi.shiori.data.scanner.AudioMetadataReader
import com.asahi.shiori.di.IoDispatcher
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.lyrics.parser.LyricParser
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LyricRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val metadataReader: AudioMetadataReader,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private data class CacheKey(
        val uri: String,
        val modifiedSec: Long,
        val embeddedFirst: Boolean,
        val preferRuby: Boolean,
        val filterCredits: Boolean
    )

    private val cache = object : LruCache<CacheKey, ParsedLyrics>(24) {}

    suspend fun loadLyrics(
        track: Track,
        embeddedFirst: Boolean,
        preferRuby: Boolean,
        filterCredits: Boolean = false
    ): ParsedLyrics = withContext(ioDispatcher) {
        val key = CacheKey(
            uri = track.uri.toString(),
            modifiedSec = track.dateModifiedSec,
            embeddedFirst = embeddedFirst,
            preferRuby = preferRuby,
            filterCredits = filterCredits
        )
        synchronized(cache) {
            cache.get(key)?.let { return@withContext it }
        }
        val raw = metadataReader.loadLyrics(
            context = context,
            track = track,
            embeddedFirst = embeddedFirst,
            preferRuby = preferRuby
        )
        val parsed = LyricParser.parse(raw, filterCredits = filterCredits)
        synchronized(cache) {
            cache.put(key, parsed)
        }
        parsed
    }

    fun clearCache() {
        synchronized(cache) {
            cache.evictAll()
        }
    }
}
