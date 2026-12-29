package com.asahi.shiori.lyrics.ruby

import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.lyrics.parser.LyricCreditFilter
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Collections

/**
 * On-demand local-cache repository for Ruby dictionaries shared across Android and Desktop.
 *
 * - Never syncs on app launch; fetches rules strictly on demand when playing a Japanese track
 *   that still has unannotated kanji.
 * - Caches per-song `.txt` rule files and per-song ETags under `cacheRoot/songs`
 *   so replayed tracks resolve locally and edits to one song never invalidate other songs' caches.
 */
class RubyDictRepository(
    private val cacheRootDir: File,
    private val client: RubyDictClient = RubyDictClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val cacheRoot: File by lazy {
        cacheRootDir.apply { mkdirs() }
    }
    private val songsCacheDir: File by lazy {
        File(cacheRoot, "songs").apply { mkdirs() }
    }
    private val indexFile: File get() = File(cacheRoot, "index.min.json")
    private val indexEtagFile: File get() = File(cacheRoot, "index.etag")
    private val indexRepoFile: File get() = File(cacheRoot, "index.repo")

    private val indexMutex = Mutex()

    @Volatile
    private var cachedIndex: RubyDictIndex? = null

    @Volatile
    private var cachedIndexRepoUrl: String? = null

    @Volatile
    private var lastIndexRefreshMs: Long = 0L

    private val revalidatedSongIds: MutableSet<String> = Collections.synchronizedSet(HashSet())

    private val _cacheInfo = MutableStateFlow(RubyDictCacheInfo())
    val cacheInfo: StateFlow<RubyDictCacheInfo> = _cacheInfo.asStateFlow()

    suspend fun loadLocalStats() = withContext(ioDispatcher) {
        updateCachedSongCount()
    }

    suspend fun clearCache() = withContext(ioDispatcher) {
        indexMutex.withLock {
            cachedIndex = null
            cachedIndexRepoUrl = null
            lastIndexRefreshMs = 0L
            revalidatedSongIds.clear()
            runCatching {
                indexFile.delete()
                indexEtagFile.delete()
                indexRepoFile.delete()
                File(cacheRoot, "index.meta").delete()
                songsCacheDir.listFiles()?.forEach { it.delete() }
            }
            _cacheInfo.value = RubyDictCacheInfo(cachedSongCount = 0)
        }
    }

    suspend fun resolveOverlay(
        track: MediaTrack,
        lyrics: ParsedLyrics,
        settings: AppSettings
    ): ParsedLyrics? = resolveOverlay(
        title = track.title,
        artist = track.artist,
        durationMs = track.durationMs,
        lyrics = lyrics,
        settings = settings
    )

    suspend fun resolveOverlay(
        title: String,
        artist: String,
        durationMs: Long,
        lyrics: ParsedLyrics,
        settings: AppSettings
    ): ParsedLyrics? = withContext(ioDispatcher) {
        if (!settings.onlineRubyDictEnabled) return@withContext null
        if (lyrics.isEmpty) return@withContext null
        if (!RubyDictMatcher.containsJapaneseKana(lyrics)) return@withContext null
        if (!RubyDictMatcher.hasUnannotatedKanji(lyrics)) return@withContext null

        val durationSec = (durationMs / 1000L).toInt().takeIf { it > 0 }
        val lyricMinHash = LyricsMinHash.compute(
            lyrics.lines
                .filterNot { it.isInterlude || LyricCreditFilter.isCreditLine(it.plainText) }
                .map { it.plainText }
        )
        val minhashHex = lyricMinHash?.let { LyricsMinHash.encodeHex(it) }

        // 1. Reserved centralized backend API (pure single-song on-demand lookup when configured)
        val apiUrl = settings.rubyDictApiUrl.trim()
        if (apiUrl.isNotEmpty()) {
            val apiResp = client.queryBackendApi(
                apiBaseUrl = apiUrl,
                request = RubyMatchRequest(
                    title = title,
                    artist = artist,
                    durationSec = durationSec,
                    minhashHex = minhashHex
                )
            )
            if (apiResp != null) {
                saveSongRulesToDisk(apiResp.songId, apiResp.rules.joinToString("\n"), etag = null)
                val overlaid = RubyDictMatcher.applyRulesWithVerification(lyrics, apiResp.rules)
                if (overlaid != null) return@withContext overlaid
            }
        }

        // 2. Public GitHub static repository: lazy lookup + single-song on-demand fetch with per-song ETag
        val repoBase = settings.rubyDictRepoUrl.trim().ifEmpty { DEFAULT_RUBY_DICT_REPO_URL }
        val match = findMatchOnDemand(
            repoBase = repoBase,
            title = title,
            artist = artist,
            durationSec = durationSec,
            lyricMinHash = lyricMinHash
        ) ?: return@withContext null

        val rawRules = fetchOrLoadSongRules(repoBase, match) ?: return@withContext null
        val rules = RubyDictParser.parseRuleLines(rawRules)
        if (rules.isEmpty()) return@withContext null
        RubyDictMatcher.applyRulesWithVerification(lyrics, rules)
    }

    private suspend fun findMatchOnDemand(
        repoBase: String,
        title: String,
        artist: String,
        durationSec: Int?,
        lyricMinHash: IntArray?
    ): RubyDictIndexEntry? {
        var index = loadDiskIndexIfMatchesRepo(repoBase)
        if (index == null) {
            index = refreshLookupIndex(repoBase)
        }
        val firstMatch = index?.let {
            RubyDictMatcher.findBestCandidate(it, title, artist, durationSec, lyricMinHash)
        }
        if (firstMatch != null) return firstMatch

        // Cache miss on this song: refresh the directory at most once per cooldown window
        val now = System.currentTimeMillis()
        if ((now - lastIndexRefreshMs) >= INDEX_MISS_COOLDOWN_MS) {
            val refreshed = refreshLookupIndex(repoBase)
            if (refreshed != null && refreshed !== index) {
                return RubyDictMatcher.findBestCandidate(refreshed, title, artist, durationSec, lyricMinHash)
            }
        }
        return null
    }

    private suspend fun refreshLookupIndex(repoBase: String): RubyDictIndex? = indexMutex.withLock {
        val now = System.currentTimeMillis()
        val existing = loadDiskIndexIfMatchesRepo(repoBase)
        if (existing != null && (now - lastIndexRefreshMs) < INDEX_MISS_COOLDOWN_MS) {
            return@withLock existing
        }
        val etag = if (existing != null && indexEtagFile.exists()) {
            runCatching { indexEtagFile.readText(Charsets.UTF_8).trim() }.getOrNull()
        } else {
            null
        }
        lastIndexRefreshMs = now
        when (val res = client.fetchStaticIndex(repoBase, etag)) {
            is StaticIndexFetchResult.NotModified -> existing
            is StaticIndexFetchResult.Updated -> {
                val parsed = RubyDictParser.parseIndexJson(res.rawJson)
                if (parsed != null) {
                    runCatching {
                        indexFile.writeText(res.rawJson, Charsets.UTF_8)
                        indexRepoFile.writeText(repoBase, Charsets.UTF_8)
                        if (!res.etag.isNullOrBlank()) {
                            indexEtagFile.writeText(res.etag, Charsets.UTF_8)
                        } else {
                            indexEtagFile.delete()
                        }
                    }
                    cachedIndex = parsed
                    cachedIndexRepoUrl = repoBase
                    parsed
                } else {
                    existing
                }
            }
            StaticIndexFetchResult.Failed -> existing
        }
    }

    private fun fetchOrLoadSongRules(repoBase: String, entry: RubyDictIndexEntry): String? {
        val cached = loadSongRulesFromDisk(entry.id)
        if (cached != null && entry.id in revalidatedSongIds) {
            return cached
        }
        val cachedEtag = if (cached != null) loadSongEtagFromDisk(entry.id) else null
        return when (val res = client.fetchStaticSongRules(repoBase, entry.path, cachedEtag)) {
            is StaticSongFetchResult.NotModified -> {
                revalidatedSongIds.add(entry.id)
                cached
            }
            is StaticSongFetchResult.Updated -> {
                saveSongRulesToDisk(entry.id, res.rawRules, res.etag)
                revalidatedSongIds.add(entry.id)
                res.rawRules
            }
            StaticSongFetchResult.Failed -> cached
        }
    }

    private fun loadDiskIndexIfMatchesRepo(repoBase: String): RubyDictIndex? {
        if (cachedIndex != null && cachedIndexRepoUrl == repoBase) {
            return cachedIndex
        }
        if (!indexFile.exists()) return null
        val savedRepo = runCatching {
            indexRepoFile.takeIf { it.exists() }?.readText(Charsets.UTF_8)?.trim()
        }.getOrNull()
        if (!savedRepo.isNullOrEmpty() && savedRepo != repoBase) {
            return null
        }
        val parsed = runCatching {
            RubyDictParser.parseIndexJson(indexFile.readText(Charsets.UTF_8))
        }.getOrNull()
        if (parsed != null) {
            cachedIndex = parsed
            cachedIndexRepoUrl = repoBase
        }
        return parsed
    }

    private fun songCacheFile(songId: String): File {
        val safe = songId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(songsCacheDir, "$safe.txt")
    }

    private fun songEtagFile(songId: String): File {
        val safe = songId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(songsCacheDir, "$safe.etag")
    }

    private fun loadSongRulesFromDisk(songId: String): String? {
        val file = songCacheFile(songId)
        if (!file.exists()) return null
        return runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
    }

    private fun loadSongEtagFromDisk(songId: String): String? {
        val file = songEtagFile(songId)
        if (!file.exists()) return null
        return runCatching { file.readText(Charsets.UTF_8).trim().takeIf { it.isNotEmpty() } }.getOrNull()
    }

    private fun saveSongRulesToDisk(songId: String, raw: String, etag: String?) {
        runCatching {
            songCacheFile(songId).writeText(raw, Charsets.UTF_8)
            val ef = songEtagFile(songId)
            if (!etag.isNullOrBlank()) {
                ef.writeText(etag, Charsets.UTF_8)
            } else {
                ef.delete()
            }
        }
        updateCachedSongCount()
    }

    private fun updateCachedSongCount() {
        val count = runCatching {
            songsCacheDir.listFiles { _, name -> name.endsWith(".txt") }?.size ?: 0
        }.getOrDefault(0)
        _cacheInfo.value = RubyDictCacheInfo(cachedSongCount = count)
    }

    private companion object {
        const val INDEX_MISS_COOLDOWN_MS = 10L * 60L * 1000L
    }
}
