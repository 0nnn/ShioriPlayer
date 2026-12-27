package com.asahi.shiori.lyrics.ai

import android.content.Context
import com.asahi.shiori.R
import com.asahi.shiori.domain.model.AiTargetLanguage
import com.asahi.shiori.lyrics.model.ParsedLyrics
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
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

data class AiApiConfig(
    val baseUrl: String,
    val apiKey: String,
    val model: String
)

data class AiTranslationRequestItem(
    val index: Int,
    val src: String
)

data class AiTranslationResponseItem(
    val index: Int,
    val tran: String
)

enum class AiErrorCode {
    NO_LYRICS,
    API_KEY_MISSING,
    INVALID_BASE_URL,
    ALREADY_TRANSLATED,
    REQUEST_FAILED,
    HTTP_ERROR,
    INVALID_RESPONSE
}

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

sealed interface AiConnectionTestResult {
    data class Success(val modelCount: Int, val sampleModels: List<String>) : AiConnectionTestResult
    data class Failure(
        val code: AiErrorCode,
        val detail: String? = null,
        val httpCode: Int? = null
    ) : AiConnectionTestResult
}

fun formatAiError(
    context: Context,
    code: AiErrorCode,
    detail: String? = null,
    httpCode: Int? = null
): String = when (code) {
    AiErrorCode.NO_LYRICS -> context.getString(R.string.ai_err_no_lyrics)
    AiErrorCode.API_KEY_MISSING -> context.getString(R.string.ai_err_api_key_missing)
    AiErrorCode.INVALID_BASE_URL -> context.getString(R.string.ai_err_invalid_base_url)
    AiErrorCode.ALREADY_TRANSLATED -> context.getString(R.string.ai_err_already_translated)
    AiErrorCode.HTTP_ERROR -> context.getString(
        R.string.ai_err_http,
        httpCode ?: 0,
        detail?.takeIf { it.isNotBlank() } ?: "HTTP ${httpCode ?: 0}"
    )
    AiErrorCode.REQUEST_FAILED -> detail?.takeIf { it.isNotBlank() }
        ?: context.getString(R.string.ai_err_request_failed)
    AiErrorCode.INVALID_RESPONSE -> context.getString(R.string.ai_err_invalid_response)
}

/**
 * OpenAI-compatible AI lyric translation engine inspired by Kifranei/lyricon's
 * index-aligned JSON protocol and poetic style instructions.
 *
 * - Pure non-destructive overlay: never modifies audio files or embedded tags.
 * - Translates both fully untranslated lyrics and individual lines missing translations
 *   (LRC and TTML alike), while strictly skipping lines that already have translations.
 */
@Singleton
class AiTranslationService @Inject constructor() {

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

        val candidates = collectUntranslatedCandidates(parsedLyrics)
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

        val indexToTran = translatedItems.associate { it.index to it.tran }
        return applyTranslationsToParsedLyrics(parsedLyrics, indexToTran)
    }

    fun testConnection(config: AiApiConfig): AiConnectionTestResult {
        val apiKey = config.apiKey.trim()
        if (apiKey.isEmpty()) {
            return AiConnectionTestResult.Failure(AiErrorCode.API_KEY_MISSING)
        }
        val modelsUrl = normalizeModelsUrl(config.baseUrl)
            ?: return AiConnectionTestResult.Failure(AiErrorCode.INVALID_BASE_URL)

        return try {
            val conn = (URL(modelsUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("Authorization", "Bearer $apiKey")
                setRequestProperty("Accept", "application/json")
            }
            try {
                val code = conn.responseCode
                val body = readResponseBody(conn, code)
                if (code !in 200..299) {
                    val detail = extractApiErrorMessage(body)
                    return AiConnectionTestResult.Failure(AiErrorCode.HTTP_ERROR, detail = detail, httpCode = code)
                }
                val models = parseModelIds(body)
                AiConnectionTestResult.Success(
                    modelCount = models.size,
                    sampleModels = models.take(8)
                )
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            AiConnectionTestResult.Failure(AiErrorCode.REQUEST_FAILED, detail = e.message)
        }
    }

    private sealed interface InternalCallResult {
        data class Success(val items: List<AiTranslationResponseItem>) : InternalCallResult
        data class Failure(val code: AiErrorCode, val detail: String? = null, val httpCode: Int? = null) : InternalCallResult
    }

    internal data class ParsedTranslationCandidates(
        val hasAnyLyricLine: Boolean,
        val requestItems: List<AiTranslationRequestItem>
    )

    internal fun collectUntranslatedCandidates(parsedLyrics: ParsedLyrics): ParsedTranslationCandidates {
        var hasAnyLyricLine = false
        val requestItems = ArrayList<AiTranslationRequestItem>()
        parsedLyrics.lines.forEachIndexed { idx, line ->
            if (line.isInterlude || line.plainText.isBlank()) return@forEachIndexed
            hasAnyLyricLine = true
            if (!line.translation.isNullOrBlank()) return@forEachIndexed
            val cleanSrc = line.plainText.trim()
            if (shouldRequestTranslation(cleanSrc)) {
                requestItems.add(AiTranslationRequestItem(index = idx, src = cleanSrc))
            }
        }
        return ParsedTranslationCandidates(hasAnyLyricLine = hasAnyLyricLine, requestItems = requestItems)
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
        val userPayload = buildUserJsonPayload(requestItems)
        val requestIndices = requestItems.map { it.index }.toSet()

        val rawResponse = try {
            postChatCompletion(endpoint, apiKey, model, systemPrompt, userPayload, includeJsonResponseFormat = true)
        } catch (e: ApiHttpException) {
            // Some OpenAI-compatible gateways reject response_format=json_object with HTTP 400; retry once without it
            if (e.httpCode == 400) {
                try {
                    postChatCompletion(endpoint, apiKey, model, systemPrompt, userPayload, includeJsonResponseFormat = false)
                } catch (retryEx: ApiHttpException) {
                    return InternalCallResult.Failure(AiErrorCode.HTTP_ERROR, retryEx.detail, retryEx.httpCode)
                } catch (retryEx: Exception) {
                    return InternalCallResult.Failure(AiErrorCode.REQUEST_FAILED, retryEx.message)
                }
            } else {
                return InternalCallResult.Failure(AiErrorCode.HTTP_ERROR, e.detail, e.httpCode)
            }
        } catch (e: Exception) {
            return InternalCallResult.Failure(AiErrorCode.REQUEST_FAILED, e.message)
        }

        val assistantText = extractAssistantContent(rawResponse)
            ?: return InternalCallResult.Failure(AiErrorCode.INVALID_RESPONSE)

        val parsed = parseTranslationResponse(assistantText, requestIndices)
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

        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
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
                throw ApiHttpException(code, extractApiErrorMessage(body))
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

    private fun parseModelIds(responseBody: String): List<String> {
        return runCatching {
            val root = json.parseToJsonElement(responseBody).jsonObject
            val data = root["data"]?.jsonArray ?: return emptyList()
            data.mapNotNull { item ->
                (item as? JsonObject)?.get("id")?.jsonPrimitive?.contentOrNull?.trim()
            }.filter { it.isNotEmpty() }
        }.getOrDefault(emptyList())
    }

    internal fun buildUserJsonPayload(items: List<AiTranslationRequestItem>): String {
        return buildJsonObject {
            put("lyrics", buildJsonArray {
                for (item in items) {
                    add(buildJsonObject {
                        put("index", item.index)
                        put("src", item.src)
                    })
                }
            })
        }.toString()
    }

    internal fun parseTranslationResponse(
        assistantText: String,
        requestIndices: Set<Int>
    ): List<AiTranslationResponseItem>? {
        val stripped = stripMarkdownFences(assistantText).trim()
        val jsonCandidate = extractJsonObjectSlice(stripped) ?: return null
        return runCatching {
            val root = json.parseToJsonElement(jsonCandidate).jsonObject
            val arr = (root["translated"] as? JsonArray)
                ?: (root["translations"] as? JsonArray)
                ?: return null
            val accepted = LinkedHashMap<Int, AiTranslationResponseItem>()
            for (el in arr) {
                val obj = el as? JsonObject ?: continue
                val idx = obj["index"]?.jsonPrimitive?.intOrNull
                    ?: obj["index"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                    ?: continue
                if (idx !in requestIndices || idx in accepted) continue
                val rawTran = obj["tran"]?.jsonPrimitive?.contentOrNull
                    ?: obj["text"]?.jsonPrimitive?.contentOrNull
                    ?: obj["translation"]?.jsonPrimitive?.contentOrNull
                    ?: continue
                val clean = sanitizeTranslationText(rawTran)
                if (clean.isNotEmpty()) {
                    accepted[idx] = AiTranslationResponseItem(index = idx, tran = clean)
                }
            }
            accepted.values.sortedBy { it.index }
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
        trackArtist: String,
        stylePrompt: String = DEFAULT_STYLE_PROMPT
    ): String {
        fun clean(s: String, fallback: String) =
            s.replace("\n", " ").replace("\r", " ").trim().ifEmpty { fallback }

        return CORE_PROMPT
            .replace("{target}", targetLanguage.promptName)
            .replace("{title}", clean(trackTitle, "Unknown Track"))
            .replace("{artist}", clean(trackArtist, "Unknown Artist"))
            .replace("{style_prompt}", stylePrompt.trim().ifEmpty { DEFAULT_STYLE_PROMPT })
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://api.openai.com/v1"
        const val DEFAULT_MODEL = "gpt-4o-mini"

        private val ANY_TIMESTAMP_TOKEN_REGEX = Regex(
            "[\\[<]\\d{1,3}:\\d{1,2}(?:\\.\\d{1,3})?[\\]>]"
        )

        /**
         * Prompt structure and style guidelines adapted from Kifranei/lyricon (Apache-2.0).
         */
        const val DEFAULT_STYLE_PROMPT: String =
            "语境迁移：贴合背景、身份和情感。\n" +
                "隐喻转化：替换为本地惯用比喻，舍字面保意境。\n" +
                "曲风适配：民谣克制留白，摇滚直接锋利，说唱押韵顺 flow。\n" +
                "习惯优先：完全用目标语言习惯用语和自然语序，杜绝翻译腔。"

        private val CORE_PROMPT: String = """
你是歌词翻译引擎api。

# 元数据
目标语言："{target}"
歌曲："{title}"
歌手名："{artist}"

# 规则
1. 跳过(不输出)：纯目标语言行、纯数字/标点/空白、无意义衬词(如 la la la)。
2. 仅翻译非目标语言或语言归属不明的行。
3. 使用原 index，升序，不重复，不新增或遗漏。
4. 译文自然流畅，不加括号注释，严格保持 index 对应。

# 示例（目标语言为简体中文时）
输入JSON：{"lyrics":[{"index":0,"src":"Hello"},{"index":1,"src":"你好"}]}
输出JSON：{"translated":[{"index":0,"tran":"你好"}]}

# 风格要求（仅用于译文措辞，不得破坏上述协议）
```
{style_prompt}
```
""".trimIndent()

        fun shouldRequestTranslation(text: String): Boolean {
            if (text.isBlank()) return false
            return text.any { it.isLetter() }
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
    }
}
