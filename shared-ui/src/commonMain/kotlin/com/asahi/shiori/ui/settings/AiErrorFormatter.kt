package com.asahi.shiori.ui.settings

import com.asahi.shiori.lyrics.ai.AiConnectionTestResult
import com.asahi.shiori.lyrics.ai.AiErrorCode
import com.asahi.shiori.ui.strings.LyricServiceStrings

// Remote error bodies and exception messages can echo the Authorization header.
internal fun formatAiError(s: LyricServiceStrings, error: AiConnectionTestResult.Failure): String =
    when (error.code) {
        AiErrorCode.NO_LYRICS -> s.noLyrics
        AiErrorCode.API_KEY_MISSING -> s.missingKey
        AiErrorCode.INVALID_BASE_URL -> s.invalidUrl
        AiErrorCode.ALREADY_TRANSLATED -> s.translated
        AiErrorCode.HTTP_ERROR -> error.httpCode?.let { "${s.failed} · HTTP $it" } ?: s.failed
        AiErrorCode.REQUEST_FAILED -> s.failed
        AiErrorCode.INVALID_RESPONSE -> s.invalidResponse
    }
