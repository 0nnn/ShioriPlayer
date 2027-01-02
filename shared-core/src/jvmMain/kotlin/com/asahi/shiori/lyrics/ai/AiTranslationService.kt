package com.asahi.shiori.lyrics.ai

import com.asahi.shiori.domain.model.AiTargetLanguage
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.lyrics.parser.LyricCreditFilter
import com.asahi.shiori.lyrics.ruby.CjkVariantFolder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocketFactory

data class AiTranslationRequestItem(
    val id: Int,
    val src: String,
    val lineIndices: List<Int>
)

data class AiTranslationResponseItem(
    val id: Int,
    val tran: String
)

sealed interface AiParsedTranslateResult {
    data class Success(
        val updatedLyrics: ParsedLyrics,
        val translationsByIndex: Map<Int, String>,
        val translationCount: Int
    ) : AiParsedTranslateResult

    data class Failure(
        val code: AiErrorCode,
        val detail: String? = null,
        val httpCode: Int? = null
    ) : AiParsedTranslateResult
}

/**
 * OpenAI-compatible AI lyric translation engine shared across Android and Desktop.
 *
 * - Pure non-destructive overlay: never modifies audio files or embedded tags.
 * - Filters production credits, vocal fillers, and lines already in the target language locally.
 * - Deduplicates repeated lyric lines and uses compact `id|text` -> `{"id":"tran"}` payloads
 *   to cut prompt/output tokens and keep chorus translations consistent.
 */
class AiTranslationService(
    private val sslSocketFactory: SSLSocketFactory? = null
) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private class ApiHttpException(val httpCode: Int, val detail: String?) : IOException(detail ?: "HTTP $httpCode")

    fun translateParsedLyrics(
        parsedLyrics: ParsedLyrics,
        trackTitle: String,
        trackArtist: String,
        config: AiApiConfig,
        targetLanguage: AiTargetLanguage
    ): AiParsedTranslateResult {
        if (parsedLyrics.isEmpty) {
            return AiParsedTranslateResult.Failure(AiErrorCode.NO_LYRICS)
        }
        val apiKey = config.apiKey.trim()
        if (apiKey.isEmpty()) {
            return AiParsedTranslateResult.Failure(AiErrorCode.API_KEY_MISSING)
        }
        val model = config.model.trim().ifEmpty { DEFAULT_MODEL }
        val endpoint = normalizeChatCompletionsUrl(config.baseUrl)
            ?: return AiParsedTranslateResult.Failure(AiErrorCode.INVALID_BASE_URL)

        val candidates = collectUntranslatedCandidates(parsedLyrics, targetLanguage)
        if (!candidates.hasAnyLyricLine) {
            return AiParsedTranslateResult.Failure(AiErrorCode.NO_LYRICS)
        }
        if (candidates.requestItems.isEmpty()) {
            return AiParsedTranslateResult.Failure(AiErrorCode.ALREADY_TRANSLATED)
        }

        val translatedItems = when (
            val call = requestTranslations(
                endpoint = endpoint,
                apiKey = apiKey,
                model = model,
                trackTitle = trackTitle,
                trackArtist = trackArtist,
                targetLanguage = targetLanguage,
                requestItems = candidates.requestItems
            )
        ) {
            is InternalCallResult.Failure -> {
                return AiParsedTranslateResult.Failure(call.code, call.detail, call.httpCode)
            }
            is InternalCallResult.Success -> call.items
        }

        val idToItem = candidates.requestItems.associateBy { it.id }
        val indexToTran = LinkedHashMap<Int, String>(translatedItems.size * 2)
        for (res in translatedItems) {
            val item = idToItem[res.id] ?: continue
            for (lineIdx in item.lineIndices) {
                indexToTran[lineIdx] = res.tran
            }
        }
        return applyTranslationsToParsedLyrics(parsedLyrics, indexToTran)
    }

    suspend fun testConnection(config: AiApiConfig): AiConnectionTestResult = withContext(Dispatchers.IO) {
        val key = config.apiKey.trim()
        if (key.isEmpty()) return@withContext AiConnectionTestResult.Failure(AiErrorCode.API_KEY_MISSING)
        val endpoint = normalizeModelsUrl(config.baseUrl)
            ?: return@withContext AiConnectionTestResult.Failure(AiErrorCode.INVALID_BASE_URL)
        val customSslFactory = this@AiTranslationService.sslSocketFactory
        val connection = try {
            (URL(endpoint).openConnection() as HttpURLConnection).apply {
                if (this is HttpsURLConnection && customSslFactory != null) {
                    this.sslSocketFactory = customSslFactory
                }
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("Authorization", "Bearer $key")
                setRequestProperty("Accept", "application/json")
            }
        } catch (_: Exception) {
            return@withContext AiConnectionTestResult.Failure(AiErrorCode.INVALID_BASE_URL)
        }
        suspendCancellableCoroutine<AiConnectionTestResult> { continuation ->
            // Cancellation can originate on the UI thread. Disconnect the blocking read on IO.
            continuation.invokeOnCancellation {
                Dispatchers.IO.dispatch(EmptyCoroutineContext) { connection.disconnect() }
            }
            if (!continuation.isActive) return@suspendCancellableCoroutine
            val result = try {
                val code = connection.responseCode
                if (code !in 200..299) {
                    AiConnectionTestResult.Failure(AiErrorCode.HTTP_ERROR, httpCode = code)
                } else {
                    modelListResult(readResponseBody(connection, code), key)
                }
            } catch (_: Exception) {
                AiConnectionTestResult.Failure(AiErrorCode.REQUEST_FAILED)
            } finally {
                connection.disconnect()
            }
            continuation.resume(result)
        }
    }

    internal fun modelListResult(body: String, key: String): AiConnectionTestResult {
        val invalid = AiConnectionTestResult.Failure(AiErrorCode.INVALID_RESPONSE)
        val data = runCatching { json.parseToJsonElement(body).jsonObject["data"] as? JsonArray }
            .getOrNull() ?: return invalid
        val ids = data.mapNotNull {
            val id = (it as? JsonObject)?.get("id") as? JsonPrimitive
            id?.takeIf { value -> value.isString }?.content?.trim()?.takeIf(String::isNotEmpty)
        }
        if (data.isNotEmpty() && ids.isEmpty()) return invalid
        return AiConnectionTestResult.Success(ids.size, ids.filterNot { it.contains(key) }.take(8))
    }

    private sealed interface InternalCallResult {
        data class Success(val items: List<AiTranslationResponseItem>) : InternalCallResult
        data class Failure(val code: AiErrorCode, val detail: String? = null, val httpCode: Int? = null) : InternalCallResult
    }

    internal data class ParsedTranslationCandidates(
        val hasAnyLyricLine: Boolean,
        val requestItems: List<AiTranslationRequestItem>
    )

    internal fun collectUntranslatedCandidates(
        parsedLyrics: ParsedLyrics,
        targetLanguage: AiTargetLanguage = AiTargetLanguage.ZH_CN
    ): ParsedTranslationCandidates {
        var hasAnyLyricLine = false
        var songHasJapaneseKana = false
        var songHasHangul = false

        for (line in parsedLyrics.lines) {
            if (line.isInterlude || line.plainText.isBlank()) continue
            val trimmed = line.plainText.trim()
            if (LyricCreditFilter.isCreditLine(trimmed)) continue
            hasAnyLyricLine = true
            for (ch in trimmed) {
                if (CjkVariantFolder.isKana(ch)) songHasJapaneseKana = true
                if (isHangul(ch)) songHasHangul = true
            }
        }
        if (!hasAnyLyricLine) {
            return ParsedTranslationCandidates(hasAnyLyricLine = false, requestItems = emptyList())
        }

        val grouped = LinkedHashMap<String, Pair<String, MutableList<Int>>>()
        parsedLyrics.lines.forEachIndexed { idx, line ->
            if (line.isInterlude || line.plainText.isBlank()) return@forEachIndexed
            if (!line.translation.isNullOrBlank()) return@forEachIndexed
            val cleanSrc = line.plainText.trim()
            if (!shouldRequestTranslation(cleanSrc, targetLanguage, songHasJapaneseKana, songHasHangul)) {
                return@forEachIndexed
            }
            val key = normalizeDedupKey(cleanSrc)
            val existing = grouped[key]
            if (existing != null) {
                existing.second.add(idx)
            } else {
                grouped[key] = cleanSrc to mutableListOf(idx)
            }
        }

        val requestItems = ArrayList<AiTranslationRequestItem>(grouped.size)
        var nextId = 0
        for ((src, indices) in grouped.values) {
            requestItems.add(
                AiTranslationRequestItem(
                    id = nextId++,
                    src = src,
                    lineIndices = indices
                )
            )
        }
        return ParsedTranslationCandidates(hasAnyLyricLine = true, requestItems = requestItems)
    }

    private fun requestTranslations(
        endpoint: String,
        apiKey: String,
        model: String,
        trackTitle: String,
        trackArtist: String,
        targetLanguage: AiTargetLanguage,
        requestItems: List<AiTranslationRequestItem>
    ): InternalCallResult {
        val systemPrompt = buildSystemPrompt(
            targetLanguage = targetLanguage,
            trackTitle = trackTitle,
            trackArtist = trackArtist
        )
        val userPayload = buildCompactUserPayload(requestItems)
        val requestIds = requestItems.map { it.id }.toSet()

        val rawResponse = try {
            postChatCompletion(endpoint, apiKey, model, systemPrompt, userPayload, includeJsonResponseFormat = true)
        } catch (e: ApiHttpException) {
            // Some OpenAI-compatible gateways reject response_format=json_object with HTTP 400; retry once without it
            if (e.httpCode == 400) {
                try {
                    postChatCompletion(endpoint, apiKey, model, systemPrompt, userPayload, includeJsonResponseFormat = false)
                } catch (retryEx: ApiHttpException) {
                    return InternalCallResult.Failure(
                        AiErrorCode.HTTP_ERROR,
                        sanitizeDiagnosticText(retryEx.detail, apiKey),
                        retryEx.httpCode
                    )
                } catch (retryEx: Exception) {
                    return InternalCallResult.Failure(
                        AiErrorCode.REQUEST_FAILED,
                        sanitizeDiagnosticText(retryEx.message, apiKey)
                    )
                }
            } else {
                return InternalCallResult.Failure(
                    AiErrorCode.HTTP_ERROR,
                    sanitizeDiagnosticText(e.detail, apiKey),
                    e.httpCode
                )
            }
        } catch (e: Exception) {
            return InternalCallResult.Failure(
                AiErrorCode.REQUEST_FAILED,
                sanitizeDiagnosticText(e.message, apiKey)
            )
        }

        val assistantText = extractAssistantContent(rawResponse)
            ?: return InternalCallResult.Failure(AiErrorCode.INVALID_RESPONSE)

        val parsed = parseTranslationResponse(assistantText, requestIds)
            ?: return InternalCallResult.Failure(AiErrorCode.INVALID_RESPONSE)
        return InternalCallResult.Success(parsed)
    }

    private fun postChatCompletion(
        endpoint: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPayload: String,
        includeJsonResponseFormat: Boolean
    ): String {
        val payload = buildJsonObject {
            put("model", model)
            put("temperature", 0.3)
            if (includeJsonResponseFormat) {
                put("response_format", buildJsonObject {
                    put("type", "json_object")
                })
            }
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", systemPrompt)
                })
                add(buildJsonObject {
                    put("role", "user")
                    put("content", userPayload)
                })
            })
        }.toString()

        val customSslFactory = this@AiTranslationService.sslSocketFactory
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            if (this is HttpsURLConnection && customSslFactory != null) {
                this.sslSocketFactory = customSslFactory
            }
            requestMethod = "POST"
            instanceFollowRedirects = false
            doOutput = true
            connectTimeout = 20_000
            readTimeout = 90_000
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            conn.outputStream.use { os ->
                os.write(payload.toByteArray(Charsets.UTF_8))
                os.flush()
            }
            val code = conn.responseCode
            val body = readResponseBody(conn, code)
            if (code !in 200..299) {
                throw ApiHttpException(code, sanitizeDiagnosticText(extractApiErrorMessage(body), apiKey))
            }
            body
        } finally {
            conn.disconnect()
        }
    }

    private fun readResponseBody(conn: HttpURLConnection, code: Int): String {
        val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
        if (stream == null) return ""
        return BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
    }

    internal fun extractAssistantContent(responseBody: String): String? {
        return runCatching {
            val root = json.parseToJsonElement(responseBody).jsonObject
            val choices = root["choices"]?.jsonArray ?: return null
            val firstChoice = choices.firstOrNull()?.jsonObject ?: return null
            val message = firstChoice["message"]?.jsonObject ?: return null
            val contentEl = message["content"] ?: return null
            when (contentEl) {
                is JsonPrimitive -> contentEl.contentOrNull
                is JsonArray -> contentEl.mapNotNull { part ->
                    (part as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull
                }.joinToString("\n")
                else -> null
            }?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    private fun extractApiErrorMessage(responseBody: String): String? {
        return runCatching {
            val root = json.parseToJsonElement(responseBody).jsonObject
            val errObj = root["error"]?.jsonObject
            errObj?.get("message")?.jsonPrimitive?.contentOrNull
                ?: root["message"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()?.take(180)
    }

    internal fun buildCompactUserPayload(items: List<AiTranslationRequestItem>): String {
        val sb = StringBuilder(items.size * 24)
        for (i in items.indices) {
            if (i > 0) sb.append('\n')
            val item = items[i]
            val clean = item.src.replace('\n', ' ').replace('\r', ' ').trim()
            sb.append(item.id).append('|').append(clean)
        }
        return sb.toString()
    }

    internal fun parseTranslationResponse(
        assistantText: String,
        requestIds: Set<Int>
    ): List<AiTranslationResponseItem>? {
        val withoutThink = THINK_BLOCK_REGEX.replace(assistantText, "").trim()
        val stripped = stripMarkdownFences(withoutThink).trim()
        val jsonCandidate = extractJsonObjectSlice(stripped) ?: return null
        return runCatching {
            val root = json.parseToJsonElement(jsonCandidate).jsonObject
            val accepted = LinkedHashMap<Int, AiTranslationResponseItem>()

            // Fallback compatibility for legacy {"translated":[{"index":0,"tran":"..."}]} format
            val arr = (root["translated"] as? JsonArray) ?: (root["translations"] as? JsonArray)
            if (arr != null) {
                for (el in arr) {
                    val obj = el as? JsonObject ?: continue
                    val id = obj["index"]?.jsonPrimitive?.intOrNull
                        ?: obj["index"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                        ?: obj["id"]?.jsonPrimitive?.intOrNull
                        ?: obj["id"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                        ?: continue
                    if (id !in requestIds || id in accepted) continue
                    val rawTran = obj["tran"]?.jsonPrimitive?.contentOrNull
                        ?: obj["text"]?.jsonPrimitive?.contentOrNull
                        ?: obj["translation"]?.jsonPrimitive?.contentOrNull
                        ?: continue
                    val clean = sanitizeTranslationText(rawTran)
                    if (clean.isNotEmpty()) {
                        accepted[id] = AiTranslationResponseItem(id = id, tran = clean)
                    }
                }
                return@runCatching accepted.values.sortedBy { it.id }
            }

            // Primary compact map format: {"0":"...","1":"..."}
            val mapObj = (root["t"] as? JsonObject) ?: root
            for ((k, v) in mapObj) {
                val id = k.trim().toIntOrNull() ?: continue
                if (id !in requestIds || id in accepted) continue
                val rawTran = (v as? JsonPrimitive)?.contentOrNull ?: continue
                val clean = sanitizeTranslationText(rawTran)
                if (clean.isNotEmpty()) {
                    accepted[id] = AiTranslationResponseItem(id = id, tran = clean)
                }
            }
            accepted.values.sortedBy { it.id }
        }.getOrNull()
    }

    internal fun applyTranslationsToParsedLyrics(
        parsedLyrics: ParsedLyrics,
        indexToTranslation: Map<Int, String>
    ): AiParsedTranslateResult.Success {
        if (indexToTranslation.isEmpty()) {
            return AiParsedTranslateResult.Success(
                updatedLyrics = parsedLyrics,
                translationsByIndex = emptyMap(),
                translationCount = 0
            )
        }
        val acceptedByIndex = LinkedHashMap<Int, String>()
        var appliedCount = 0
        val updatedLines = parsedLyrics.lines.mapIndexed { idx, line ->
            if (!line.isInterlude && line.translation.isNullOrBlank()) {
                val tran = indexToTranslation[idx]?.let(::sanitizeTranslationText)
                if (!tran.isNullOrEmpty() && !tran.equals(line.plainText.trim(), ignoreCase = true)) {
                    acceptedByIndex[idx] = tran
                    appliedCount++
                    return@mapIndexed line.copy(translation = tran)
                }
            }
            line
        }
        return AiParsedTranslateResult.Success(
            updatedLyrics = if (appliedCount > 0) ParsedLyrics.fromLines(updatedLines) else parsedLyrics,
            translationsByIndex = acceptedByIndex,
            translationCount = appliedCount
        )
    }

    fun applyCachedTranslations(
        parsedLyrics: ParsedLyrics,
        translationsByIndex: Map<Int, String>
    ): ParsedLyrics {
        if (parsedLyrics.isEmpty || translationsByIndex.isEmpty()) return parsedLyrics
        var changed = false
        val updatedLines = parsedLyrics.lines.mapIndexed { idx, line ->
            if (!line.isInterlude && line.translation.isNullOrBlank()) {
                val clean = translationsByIndex[idx]?.let(::sanitizeTranslationText)
                if (!clean.isNullOrEmpty() && !clean.equals(line.plainText.trim(), ignoreCase = true)) {
                    changed = true
                    return@mapIndexed line.copy(translation = clean)
                }
            }
            line
        }
        return if (changed) ParsedLyrics.fromLines(updatedLines) else parsedLyrics
    }

    private fun sanitizeTranslationText(raw: String): String {
        val collapsed = raw.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ').trim()
        return ANY_TIMESTAMP_TOKEN_REGEX.replace(collapsed, "").trim()
    }

    internal fun buildSystemPrompt(
        targetLanguage: AiTargetLanguage,
        trackTitle: String,
        trackArtist: String
    ): String {
        fun clean(s: String, fallback: String) =
            s.replace("\n", " ").replace("\r", " ").trim().ifEmpty { fallback }

        return CORE_PROMPT
            .replace("{target}", targetLanguage.promptName)
            .replace("{title}", clean(trackTitle, "Unknown"))
            .replace("{artist}", clean(trackArtist, "Unknown"))
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://api.openai.com/v1"
        const val DEFAULT_MODEL = "gpt-4o-mini"

        private val ANY_TIMESTAMP_TOKEN_REGEX = Regex(
            "[\\[<]\\d{1,3}:\\d{1,2}(?:\\.\\d{1,3})?[\\]>]"
        )

        private val THINK_BLOCK_REGEX = Regex(
            "<think>[\\s\\S]*?</think>",
            RegexOption.IGNORE_CASE
        )

        private val VOCAL_FILLER_TOKEN_REGEX = Regex(
            "^(?:la+|na+|da+|ra+|ha+|ah+|oh+|oo+h?|wo+a*h?|ye+a*h?|he+y+|hm+m*|uh+|hu+h?|mm+h?|ba+|pa+|sha+|do+|tu+|yo+|woo+|lalala+|nanana+|dadada+|hahaha+)$",
            RegexOption.IGNORE_CASE
        )

        private val FILLER_SPLIT_REGEX = Regex("[\\s,，、.!！?？~～…—\\-·・()（）\"'♪♫]+")

        private val CORE_PROMPT: String = """
Translate song lyrics into {target}.
Track: "{title}" - "{artist}"
Input lines are "id|lyric". Output ONLY a flat JSON object {"id":"translation"}.
Skip lines already in {target}, staff credits, or meaningless vocal fillers.
Natural idiomatic {target}, preserve poetic mood and rhythm, no translationese, no parenthetical notes.
""".trimIndent()

        fun hasTranslatableLines(
            parsedLyrics: ParsedLyrics,
            targetLanguage: AiTargetLanguage
        ): Boolean {
            if (parsedLyrics.isEmpty) return false
            var songHasJapaneseKana = false
            var songHasHangul = false
            for (line in parsedLyrics.lines) {
                if (line.isInterlude || line.plainText.isBlank()) continue
                val t = line.plainText.trim()
                if (LyricCreditFilter.isCreditLine(t)) continue
                for (ch in t) {
                    if (CjkVariantFolder.isKana(ch)) songHasJapaneseKana = true
                    if (isHangul(ch)) songHasHangul = true
                }
            }
            return parsedLyrics.lines.any { line ->
                !line.isInterlude &&
                    line.translation.isNullOrBlank() &&
                    shouldRequestTranslation(line.plainText, targetLanguage, songHasJapaneseKana, songHasHangul)
            }
        }

        fun shouldRequestTranslation(
            text: String,
            targetLanguage: AiTargetLanguage? = null,
            songHasJapaneseKana: Boolean = true,
            songHasHangul: Boolean = false
        ): Boolean {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return false
            if (!trimmed.any { it.isLetter() }) return false
            if (LyricCreditFilter.isCreditLine(trimmed)) return false
            if (isVocalFillerLine(trimmed)) return false
            if (targetLanguage != null && isAlreadyTargetLanguage(trimmed, targetLanguage, songHasJapaneseKana, songHasHangul)) {
                return false
            }
            return true
        }

        private fun isVocalFillerLine(text: String): Boolean {
            val tokens = FILLER_SPLIT_REGEX.split(text).filter { it.isNotEmpty() }
            if (tokens.isEmpty()) return true
            return tokens.all { VOCAL_FILLER_TOKEN_REGEX.matches(it) }
        }

        private fun isAlreadyTargetLanguage(
            text: String,
            targetLanguage: AiTargetLanguage,
            songHasJapaneseKana: Boolean,
            songHasHangul: Boolean
        ): Boolean {
            var hanCount = 0
            var kanaCount = 0
            var hangulCount = 0
            var latinCount = 0
            var otherLetterCount = 0

            for (ch in text) {
                when {
                    CjkVariantFolder.isKana(ch) -> kanaCount++
                    isHangul(ch) -> hangulCount++
                    isHanIdeograph(ch) -> hanCount++
                    ch in 'A'..'Z' || ch in 'a'..'z' -> latinCount++
                    ch.isLetter() -> otherLetterCount++
                }
            }
            val totalLetters = hanCount + kanaCount + hangulCount + latinCount + otherLetterCount
            if (totalLetters == 0) return true

            return when (targetLanguage) {
                AiTargetLanguage.ZH_CN, AiTargetLanguage.ZH_TW -> {
                    hanCount > 0 &&
                        kanaCount == 0 &&
                        hangulCount == 0 &&
                        otherLetterCount == 0 &&
                        !songHasJapaneseKana &&
                        !songHasHangul &&
                        hanCount * 2 >= totalLetters
                }
                AiTargetLanguage.EN -> {
                    latinCount > 0 && hanCount == 0 && kanaCount == 0 && hangulCount == 0 && otherLetterCount == 0
                }
                AiTargetLanguage.JA -> {
                    kanaCount > 0 && hangulCount == 0 && otherLetterCount == 0 && (kanaCount + hanCount) * 2 >= totalLetters
                }
            }
        }

        private fun isHanIdeograph(ch: Char): Boolean {
            val code = ch.code
            return code in 0x4E00..0x9FFF || code in 0x3400..0x4DBF || code in 0xF900..0xFAFF
        }

        private fun isHangul(ch: Char): Boolean {
            val code = ch.code
            return code in 0xAC00..0xD7AF || code in 0x1100..0x11FF || code in 0x3130..0x318F
        }

        private fun normalizeDedupKey(text: String): String {
            return text.trim().replace(Regex("\\s+"), " ")
        }

        /**
         * Computes a stable fingerprint over parsed lyric lines (timing, text, and whether each line
         * already has an embedded/sidecar translation) so cached auto-translations invalidate
         * automatically if the lyrics file changes.
         */
        fun computeLyricsFingerprint(parsedLyrics: ParsedLyrics): String {
            val sb = StringBuilder(parsedLyrics.lines.size * 24)
            parsedLyrics.lines.forEachIndexed { idx, line ->
                sb.append(idx)
                    .append('|')
                    .append(line.startMs)
                    .append('|')
                    .append(if (line.isInterlude) 'I' else 'L')
                    .append('|')
                    .append(line.plainText.trim())
                    .append('|')
                    .append(if (line.translation.isNullOrBlank()) '0' else '1')
                    .append('\n')
            }
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(sb.toString().toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        fun normalizeChatCompletionsUrl(rawBaseUrl: String): String? {
            val trimmed = rawBaseUrl.trim().trimEnd('/')
            if (trimmed.isEmpty()) return "$DEFAULT_BASE_URL/chat/completions"
            if (!trimmed.startsWith("http://", ignoreCase = true) &&
                !trimmed.startsWith("https://", ignoreCase = true)
            ) {
                return null
            }
            if (trimmed.endsWith("/chat/completions", ignoreCase = true)) {
                return trimmed
            }
            if (trimmed.endsWith("/v1", ignoreCase = true) ||
                Regex("/v\\d+$", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)
            ) {
                return "$trimmed/chat/completions"
            }
            return "$trimmed/v1/chat/completions"
        }

        fun normalizeModelsUrl(rawBaseUrl: String): String? {
            val chatUrl = normalizeChatCompletionsUrl(rawBaseUrl) ?: return null
            return chatUrl.removeSuffix("/chat/completions") + "/models"
        }

        internal fun stripMarkdownFences(text: String): String {
            var s = text.trim()
            if (s.startsWith("```")) {
                val firstNewline = s.indexOf('\n')
                if (firstNewline >= 0) {
                    s = s.substring(firstNewline + 1)
                }
                if (s.endsWith("```")) {
                    s = s.dropLast(3)
                }
            }
            return s.trim()
        }

        internal fun extractJsonObjectSlice(text: String): String? {
            val start = text.indexOf('{')
            val end = text.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            return text.substring(start, end + 1)
        }

        private val BEARER_TOKEN_REGEX = Regex("(?i)Bearer\\s+\\S+")
        private val SK_TOKEN_REGEX = Regex("sk-[A-Za-z0-9_-]{6,}")
        private val URL_USERINFO_REGEX = Regex("://[^/@\\s]+@")

        internal fun sanitizeDiagnosticText(raw: String?, secret: String): String? {
            if (raw.isNullOrBlank()) return null
            var sanitized = raw
            val trimmedSecret = secret.trim()
            if (trimmedSecret.isNotEmpty()) {
                sanitized = sanitized.replace(trimmedSecret, "[REDACTED]")
                val encoded = runCatching { URLEncoder.encode(trimmedSecret, "UTF-8") }.getOrNull()
                if (!encoded.isNullOrEmpty() && encoded != trimmedSecret) {
                    sanitized = sanitized.replace(encoded, "[REDACTED]")
                }
            }
            sanitized = BEARER_TOKEN_REGEX.replace(sanitized, "Bearer [REDACTED]")
            sanitized = SK_TOKEN_REGEX.replace(sanitized, "[REDACTED]")
            sanitized = URL_USERINFO_REGEX.replace(sanitized, "://[REDACTED]@")
            return sanitized.take(180)
        }
    }
}
