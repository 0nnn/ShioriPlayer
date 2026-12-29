package com.asahi.shiori.lyrics.ai

import android.content.Context
import com.asahi.shiori.R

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
