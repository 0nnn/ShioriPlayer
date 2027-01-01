package com.asahi.shiori.ui.settings

import com.asahi.shiori.lyrics.ai.AiConnectionTestResult
import com.asahi.shiori.lyrics.ai.AiErrorCode
import com.asahi.shiori.ui.strings.*
import org.junit.Assert.*
import org.junit.Test

class AiErrorFormatterTest {
    @Test
    fun localizedMessagesNeverIncludeRawDetails() {
        for (strings in listOf(ZhCnShioriStrings, ZhTwShioriStrings, JaShioriStrings, EnShioriStrings)) {
            for (code in AiErrorCode.entries) {
                val error = AiConnectionTestResult.Failure(code, "Bearer test-secret", 429)
                val text = formatAiError(strings.lyricServices, error)
                assertTrue(text.isNotBlank())
                assertFalse(text.contains("test-secret"))
                if (code == AiErrorCode.HTTP_ERROR) assertTrue(text.contains("429"))
            }
        }
    }
}
