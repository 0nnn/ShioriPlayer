package com.asahi.shiori.lyrics.ruby

import android.content.Context
import com.asahi.shiori.di.IoDispatcher
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.lyrics.model.ParsedLyrics
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local-cache repository for centralized Ruby dictionaries.
 *
 * - Caches `index.min.json`, ETag, and per-song `.txt` rule files under `filesDir/ruby_dict_cache`.
 * - Resolves non-intrusive furigana overlays for Japanese tracks using 32-dim MinHash + metadata +
 *   local rule-hit verification without ever modifying audio files or `.lrc` files.
 */
@Singleton
class RubyDictRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val client: RubyDictClient,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val cacheRoot: File by lazy {
        File(context.filesDir, "ruby_dict_cache").apply { mkdirs() }
    }
    private val songsCacheDir: File by lazy {
        File(cacheRoot, "songs").apply { mkdirs() }
    }
    private val indexFile: File get() = File(cacheRoot, "index.min.json")
    private val etagFile: File get() = File(cacheRoot, "index.etag")
    private val metaFile: File get() = File(cacheRoot, "index.meta")

    private val syncMutex = Mutex()

    @Volatile
    private var cachedIndex: RubyDictIndex? = null

    @Volatile
    private var lastSyncMs: Long = 0L

    enum class SyncOutcome {
        UPDATED,
        NOT_MODIFIED,
        FAILED
    }

    @Volatile
    private var launchSyncAttempted: Boolean = false

    private val _syncInfo = MutableStateFlow(RubyDictSyncInfo())
    val syncInfo: StateFlow<RubyDictSyncInfo> = _syncInfo.asStateFlow()

    suspend fun loadLocalStats() = withContext(ioDispatcher) {
        val idx = loadDiskIndexIfNeeded()
        _syncInfo.value = RubyDictSyncInfo(
            songCount = idx?.songs?.size ?: 0,
            lastSyncMs = lastSyncMs,
            isSyncing = _syncInfo.value.isSyncing
        )
    }

    suspend fun syncNow(repoBaseUrl: String): Boolean =
        syncWithOutcome(repoBaseUrl) != SyncOutcome.FAILED

    suspend fun syncWithOutcome(repoBaseUrl: String): SyncOutcome = withContext(ioDispatcher) {
        syncMutex.withLock {
            val base = repoBaseUrl.trim().ifEmpty { DEFAULT_RUBY_DICT_REPO_URL }
            _syncInfo.value = _syncInfo.value.copy(isSyncing = true)
            launchSyncAttempted = true
            try {
                val etag = etagFile.takeIf { it.exists() }?.readText(Charsets.UTF_8)?.trim()
                val res = client.fetchStaticIndex(base, etag)
                val now = System.currentTimeMillis()
                when (res) {
                    is StaticIndexFetchResult.NotModified -> {
                        val idx = loadDiskIndexIfNeeded()
                        lastSyncMs = now
                        writeMeta(now)
                        _syncInfo.value = RubyDictSyncInfo(
                            songCount = idx?.songs?.size ?: 0,
                            lastSyncMs = now,
                            isSyncing = false
                        )
                        SyncOutcome.NOT_MODIFIED
                    }
                    is StaticIndexFetchResult.Updated -> {
                        val parsed = RubyDictParser.parseIndexJson(res.rawJson)
                        if (parsed != null) {
                            indexFile.writeText(res.rawJson, Charsets.UTF_8)
                            if (!res.etag.isNullOrBlank()) {
                                etagFile.writeText(res.etag, Charsets.UTF_8)
                            }
                            // Drop cached per-song rule files so edits to existing songs take effect immediately.
                            runCatching { songsCacheDir.listFiles()?.forEach { it.delete() } }
                            cachedIndex = parsed
                            lastSyncMs = now
                            writeMeta(now)
                            _syncInfo.value = RubyDictSyncInfo(
                                songCount = parsed.songs.size,
                                lastSyncMs = now,
                                isSyncing = false
                            )
                            SyncOutcome.UPDATED
                        } else {
                            _syncInfo.value = _syncInfo.value.copy(isSyncing = false)
                            SyncOutcome.FAILED
                        }
                    }
                    StaticIndexFetchResult.Failed -> {
                        _syncInfo.value = _syncInfo.value.copy(isSyncing = false)
                        SyncOutcome.FAILED
                    }
                }
            } catch (_: Throwable) {
                _syncInfo.value = _syncInfo.value.copy(isSyncing = false)
                SyncOutcome.FAILED
            }
        }
    }

    suspend fun clearCache() = withContext(ioDispatcher) {
        syncMutex.withLock {
            cachedIndex = null
            lastSyncMs = 0L
            launchSyncAttempted = false
            runCatching {
                indexFile.delete()
                etagFile.delete()
                metaFile.delete()
                songsCacheDir.listFiles()?.forEach { it.delete() }
            }
            _syncInfo.value = RubyDictSyncInfo()
        }
    }

    suspend fun resolveOverlay(
        track: Track,
        lyrics: ParsedLyrics,
        settings: AppSettings
    ): ParsedLyrics? = withContext(ioDispatcher) {
        if (!settings.onlineRubyDictEnabled) return@withContext null
        if (lyrics.isEmpty || !RubyDictMatcher.containsJapaneseKana(lyrics)) return@withContext null

        val durationSec = (track.durationMs / 1000L).toInt().takeIf { it > 0 }
        val lyricMinHash = LyricsMinHash.compute(
            lyrics.lines
                .filterNot { it.isInterlude || com.asahi.shiori.lyrics.parser.LyricCreditFilter.isCreditLine(it.plainText) }
                .map { it.plainText }
        )
        val minhashHex = lyricMinHash?.let { LyricsMinHash.encodeHex(it) }

        // 1. Reserved centralized backend API (when configured)
        val apiUrl = settings.rubyDictApiUrl.trim()
        if (apiUrl.isNotEmpty()) {
            val apiResp = client.queryBackendApi(
                apiBaseUrl = apiUrl,
                request = RubyMatchRequest(
                    title = track.title,
                    artist = track.artist,
                    durationSec = durationSec,
                    minhashHex = minhashHex
                )
            )
            if (apiResp != null) {
                saveSongRulesToDisk(apiResp.songId, apiResp.rules.joinToString("\n"))
                val overlaid = RubyDictMatcher.applyRulesWithVerification(lyrics, apiResp.rules)
                if (overlaid != null) return@withContext overlaid
            }
        }

        // 2. Public GitHub static index (synced on every app launch + ETag cached)
        val repoBase = settings.rubyDictRepoUrl.trim().ifEmpty { DEFAULT_RUBY_DICT_REPO_URL }
        var index = loadDiskIndexIfNeeded()
        val now = System.currentTimeMillis()
        if (!launchSyncAttempted || index == null || (now - lastSyncMs) > AUTO_SYNC_INTERVAL_MS) {
            syncWithOutcome(repoBase)
            index = cachedIndex ?: loadDiskIndexIfNeeded()
        }
        val activeIndex = index ?: return@withContext null

        val match = RubyDictMatcher.findBestCandidate(
            index = activeIndex,
            title = track.title,
            artist = track.artist,
            durationSec = durationSec,
            lyricMinHash = lyricMinHash
        ) ?: return@withContext null

        val rawRules = loadSongRulesFromDisk(match.id) ?: run {
            val fetched = client.fetchStaticSongRules(repoBase, match.path) ?: return@withContext null
            saveSongRulesToDisk(match.id, fetched)
            fetched
        }
        val rules = RubyDictParser.parseRuleLines(rawRules)
        if (rules.isEmpty()) return@withContext null
        RubyDictMatcher.applyRulesWithVerification(lyrics, rules)
    }

    private fun loadDiskIndexIfNeeded(): RubyDictIndex? {
        cachedIndex?.let { return it }
        if (metaFile.exists()) {
            lastSyncMs = metaFile.readText(Charsets.UTF_8).trim().toLongOrNull() ?: 0L
        }
        if (!indexFile.exists()) return null
        val parsed = runCatching {
            RubyDictParser.parseIndexJson(indexFile.readText(Charsets.UTF_8))
        }.getOrNull()
        cachedIndex = parsed
        return parsed
    }

    private fun writeMeta(timestampMs: Long) {
        runCatching { metaFile.writeText(timestampMs.toString(), Charsets.UTF_8) }
    }

    private fun songCacheFile(songId: String): File {
        val safe = songId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(songsCacheDir, "$safe.txt")
    }

    private fun loadSongRulesFromDisk(songId: String): String? {
        val file = songCacheFile(songId)
        if (!file.exists()) return null
        return runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
    }

    private fun saveSongRulesToDisk(songId: String, raw: String) {
        runCatching { songCacheFile(songId).writeText(raw, Charsets.UTF_8) }
    }

    private companion object {
        const val AUTO_SYNC_INTERVAL_MS = 12L * 60L * 60L * 1000L
    }
}
