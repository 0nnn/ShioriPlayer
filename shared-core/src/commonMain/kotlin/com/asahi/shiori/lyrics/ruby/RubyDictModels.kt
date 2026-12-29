package com.asahi.shiori.lyrics.ruby

import com.asahi.shiori.lyrics.model.LyricLine
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.lyrics.parser.FuriganaParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs

const val DEFAULT_RUBY_DICT_REPO_URL = "https://raw.githubusercontent.com/0nnn/shiori-ruby-dict/main"

data class RubyDictIndexEntry(
    val id: String,
    val path: String,
    val title: String,
    val titleKeys: List<String>,
    val artist: String,
    val artistKey: String,
    val durationSec: Int?,
    val minhashHex: String?,
    val ruleCount: Int
) {
    val minhashSig: IntArray? by lazy { LyricsMinHash.decodeHex(minhashHex) }
}

data class RubyDictIndex(
    val schemaVersion: Int,
    val generatedAt: String,
    val songs: List<RubyDictIndexEntry>
)

/** Reserved backend API request contract (`POST {apiBaseUrl}/v1/ruby/match`). */
data class RubyMatchRequest(
    val title: String,
    val artist: String,
    val durationSec: Int?,
    val minhashHex: String?
)

/** Reserved backend API response contract. */
data class RubyBackendMatchResponse(
    val songId: String,
    val rules: List<String>
)

data class RubyDictCacheInfo(
    val cachedSongCount: Int = 0
)

object RubyDictParser {

    private val json = Json { ignoreUnknownKeys = true }

    fun parseIndexJson(raw: String): RubyDictIndex? {
        return try {
            val root = json.parseToJsonElement(raw).jsonObject
            val schemaVersion = root["schemaVersion"]?.jsonPrimitive?.intOrNull ?: 1
            val generatedAt = root["generatedAt"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val songsArr = root["songs"]?.jsonArray ?: return null
            val songs = ArrayList<RubyDictIndexEntry>(songsArr.size)
            for (elem in songsArr) {
                val obj = elem.jsonObject
                val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val path = obj["path"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (id.isEmpty() || path.isEmpty() || title.isEmpty()) continue
                val titleKeys = obj["titleKeys"]?.jsonArray?.mapNotNull {
                    it.jsonPrimitive.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() }
                } ?: listOf(CjkVariantFolder.foldMetadataKey(title)).filter { it.isNotEmpty() }
                val artist = obj["artist"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val artistKey = obj["artistKey"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: CjkVariantFolder.foldMetadataKey(artist)
                val durationSec = obj["durationSec"]?.jsonPrimitive?.intOrNull
                val minhashHex = obj["minhash"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                val ruleCount = obj["ruleCount"]?.jsonPrimitive?.intOrNull ?: 0
                songs.add(
                    RubyDictIndexEntry(
                        id = id,
                        path = path,
                        title = title,
                        titleKeys = titleKeys,
                        artist = artist,
                        artistKey = artistKey,
                        durationSec = durationSec,
                        minhashHex = minhashHex,
                        ruleCount = ruleCount
                    )
                )
            }
            RubyDictIndex(schemaVersion = schemaVersion, generatedAt = generatedAt, songs = songs)
        } catch (_: Throwable) {
            null
        }
    }

    fun parseRuleLines(rawSongFile: String): List<String> {
        val out = ArrayList<String>()
        for (raw in rawSongFile.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith('#')) continue
            if (line.contains('=') || line.contains('＝')) {
                out.add(line)
            }
        }
        return out
    }

    fun parseBackendResponse(rawJson: String): RubyBackendMatchResponse? {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val songId = root["songId"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val rulesArr = root["rules"]?.jsonArray ?: return null
            val rules = rulesArr.mapNotNull {
                it.jsonPrimitive.contentOrNull?.trim()?.takeIf { s -> s.contains('=') || s.contains('＝') }
            }
            if (songId.isEmpty() || rules.isEmpty()) return null
            RubyBackendMatchResponse(songId = songId, rules = rules)
        } catch (_: Throwable) {
            null
        }
    }
}

object RubyDictMatcher {

    /** Minimum 32-dim MinHash Jaccard similarity (10/32 = 0.3125, tolerates ~40% kana/kanji drift). */
    const val MIN_MINHASH_SIMILARITY = 0.3125f
    const val MAX_DURATION_DELTA_MINHASH_SEC = 8
    const val MAX_DURATION_DELTA_META_SEC = 6

    fun findBestCandidate(
        index: RubyDictIndex,
        title: String,
        artist: String,
        durationSec: Int?,
        lyricMinHash: IntArray?
    ): RubyDictIndexEntry? {
        if (index.songs.isEmpty()) return null

        // Pass 1: Irreversible MinHash fingerprint matching (survives translated titles + simplified kanji)
        if (lyricMinHash != null) {
            var bestEntry: RubyDictIndexEntry? = null
            var bestSim = 0f
            for (entry in index.songs) {
                val entrySig = entry.minhashSig ?: continue
                if (durationSec != null && entry.durationSec != null &&
                    abs(durationSec - entry.durationSec) > MAX_DURATION_DELTA_MINHASH_SEC
                ) {
                    continue
                }
                val sim = LyricsMinHash.jaccardSimilarity(lyricMinHash, entrySig)
                if (sim >= MIN_MINHASH_SIMILARITY && sim > bestSim) {
                    bestSim = sim
                    bestEntry = entry
                }
            }
            if (bestEntry != null) return bestEntry
        }

        // Pass 2: Metadata fallback (folded title + duration ±6s or artist overlap)
        val normTitle = CjkVariantFolder.foldMetadataKey(title)
        val normArtist = CjkVariantFolder.foldMetadataKey(artist)
        if (normTitle.isEmpty()) return null

        var bestMeta: RubyDictIndexEntry? = null
        var bestScore = 0
        for (entry in index.songs) {
            val titleMatch = entry.titleKeys.any { it == normTitle }
            if (!titleMatch) continue

            val durOk = durationSec != null &&
                entry.durationSec != null &&
                abs(durationSec - entry.durationSec) <= MAX_DURATION_DELTA_META_SEC
            val artistOk = normArtist.isNotEmpty() &&
                entry.artistKey.isNotEmpty() &&
                (normArtist == entry.artistKey ||
                    normArtist.contains(entry.artistKey) ||
                    entry.artistKey.contains(normArtist))

            if (!durOk && !artistOk) continue
            val score = (if (durOk) 2 else 0) + (if (artistOk) 2 else 0)
            if (score > bestScore) {
                bestScore = score
                bestMeta = entry
            }
        }
        return bestMeta
    }

    /**
     * Applies dictionary [rules] onto [lyrics] without overwriting existing embedded/local rubies.
     * Verifies at least `min(2, rules.size)` distinct rules actually hit the lyrics before accepting.
     */
    fun applyRulesWithVerification(
        lyrics: ParsedLyrics,
        rules: List<String>
    ): ParsedLyrics? {
        if (lyrics.isEmpty || rules.isEmpty()) return null
        val resolver = FuriganaParser.createGlobalRubyResolver(rules) ?: return null

        var addedSpanCount = 0
        val updatedLines = ArrayList<LyricLine>(lyrics.lines.size)
        for (line in lyrics.lines) {
            if (line.isInterlude || line.plainText.isBlank()) {
                updatedLines.add(line)
                continue
            }
            val extra = resolver.resolveForLine(
                plainText = line.plainText,
                occupied = line.rubies,
                applyAnnotations = true
            )
            if (extra.isNotEmpty()) {
                addedSpanCount += extra.size
                val merged = (line.rubies + extra).sortedBy { it.startIndex }
                updatedLines.add(line.copy(rubies = merged))
            } else {
                updatedLines.add(line)
            }
        }

        val minRequiredHits = minOf(2, rules.size)
        if (resolver.matchedRuleKeys.size < minRequiredHits || addedSpanCount == 0) {
            return null
        }
        return ParsedLyrics.fromLines(updatedLines)
    }

    fun containsJapaneseKana(lyrics: ParsedLyrics): Boolean {
        for (line in lyrics.lines) {
            val t = line.plainText
            for (i in t.indices) {
                if (CjkVariantFolder.isKana(t[i])) return true
            }
        }
        return false
    }

    fun hasUnannotatedKanji(lyrics: ParsedLyrics): Boolean {
        for (line in lyrics.lines) {
            if (line.isInterlude || line.plainText.isBlank()) continue
            val t = line.plainText
            if (com.asahi.shiori.lyrics.parser.LyricCreditFilter.isCreditLine(t)) continue
            for (i in t.indices) {
                if (!isKanji(t[i])) continue
                val covered = line.rubies.any { i in it.startIndex..it.endIndex }
                if (!covered) return true
            }
        }
        return false
    }

    private fun isKanji(ch: Char): Boolean {
        val code = ch.code
        return code in 0x4E00..0x9FFF ||
            code in 0x3400..0x4DBF ||
            code in 0xF900..0xFAFF ||
            code == 0x3005
    }
}
