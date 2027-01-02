package com.asahi.shiori.lyrics.ai

data class AiApiConfig(
    val baseUrl: String,
    val apiKey: String,
    val model: String
) {
    override fun toString(): String {
        val redactedKey = if (apiKey.isBlank()) "" else "<redacted>"
        return "AiApiConfig(baseUrl=$baseUrl, apiKey=$redactedKey, model=$model)"
    }
}

enum class AiErrorCode {
    NO_LYRICS,
    API_KEY_MISSING,
    INVALID_BASE_URL,
    ALREADY_TRANSLATED,
    REQUEST_FAILED,
    HTTP_ERROR,
    INVALID_RESPONSE
}

sealed interface AiConnectionTestResult {
    data class Success(val modelCount: Int, val sampleModels: List<String>) : AiConnectionTestResult
    data class Failure(
        val code: AiErrorCode,
        val detail: String? = null,
        val httpCode: Int? = null
    ) : AiConnectionTestResult
}
