package com.asahi.shiori.lyrics.ai

import com.asahi.shiori.domain.model.AiTargetLanguage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.security.MessageDigest

/**
 * Persistent disk cache for auto-translated lyrics shared across Android and Desktop.
 *
 * Keyed by `(trackUri, targetLanguage)` with a SHA-256 lyrics fingerprint stored inside each entry,
 * so edits to embedded or external sidecar lyrics automatically invalidate stale cache entries.
 * Never modifies audio files.
 */
class AiTranslationCache(
    private val cacheDirRoot: File
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val cacheDir: File by lazy {
        cacheDirRoot.apply { mkdirs() }
    }

    private fun cacheFile(trackUri: String, targetLanguage: AiTargetLanguage): File {
        val key = "$trackUri|${targetLanguage.name}"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(cacheDir, "$digest.json")
    }

    /**
     * Returns the cached `lineIndex -> translation` map when the stored fingerprint matches
     * [expectedFingerprint] (may be empty if the model determined no lines needed translation),
     * or `null` on a cache miss / fingerprint mismatch.
     */
    fun get(
        trackUri: String,
        targetLanguage: AiTargetLanguage,
        expectedFingerprint: String
    ): Map<Int, String>? {
        val file = cacheFile(trackUri, targetLanguage)
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            val raw = file.readText(Charsets.UTF_8)
            val root = json.parseToJsonElement(raw).jsonObject
            val storedFingerprint = root["fingerprint"]?.jsonPrimitive?.contentOrNull
            if (storedFingerprint != expectedFingerprint) return null
            val translationsObj = root["translations"] as? JsonObject ?: return emptyMap()
            val mapped = LinkedHashMap<Int, String>(translationsObj.size)
            for ((k, v) in translationsObj) {
                val idx = k.toIntOrNull() ?: continue
                val text = v.jsonPrimitive.contentOrNull
                if (!text.isNullOrBlank()) mapped[idx] = text
            }
            mapped
        }.getOrNull()
    }

    fun put(
        trackUri: String,
        targetLanguage: AiTargetLanguage,
        fingerprint: String,
        translationsByIndex: Map<Int, String>
    ) {
        runCatching {
            if (!cacheDir.exists()) cacheDir.mkdirs()
            val payload = buildJsonObject {
                put("fingerprint", fingerprint)
                put("translations", buildJsonObject {
                    for ((idx, tran) in translationsByIndex) {
                        if (tran.isNotBlank()) put(idx.toString(), tran)
                    }
                })
            }.toString()
            cacheFile(trackUri, targetLanguage).writeText(payload, Charsets.UTF_8)
        }
    }

    fun clearAll(): Int {
        return runCatching {
            val files = cacheDir.listFiles() ?: return 0
            var deleted = 0
            for (f in files) {
                if (f.isFile && f.delete()) deleted++
            }
            deleted
        }.getOrDefault(0)
    }
}
