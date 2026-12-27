package com.asahi.shiori.lyrics

import com.asahi.shiori.domain.model.AiTargetLanguage
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.lyrics.ai.AiApiConfig
import com.asahi.shiori.lyrics.ai.AiErrorCode
import com.asahi.shiori.lyrics.ai.AiParsedTranslateResult
import com.asahi.shiori.lyrics.ai.AiTranslationRequestItem
import com.asahi.shiori.lyrics.ai.AiTranslationService
import com.asahi.shiori.lyrics.parser.LrcLyricParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiTranslationServiceTest {

    private val service = AiTranslationService()

    @Test
    fun normalizeChatCompletionsUrl_supportsAllOpenAiCompatibleVariants() {
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            AiTranslationService.normalizeChatCompletionsUrl("")
        )
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            AiTranslationService.normalizeChatCompletionsUrl("https://api.openai.com")
        )
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            AiTranslationService.normalizeChatCompletionsUrl("https://api.openai.com/v1/")
        )
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            AiTranslationService.normalizeChatCompletionsUrl("https://api.deepseek.com/v1/chat/completions")
        )
        assertEquals(
            "https://my-proxy.example.com/v2/chat/completions",
            AiTranslationService.normalizeChatCompletionsUrl("https://my-proxy.example.com/v2")
        )
        assertEquals(
            "https://api.openai.com/v1/models",
            AiTranslationService.normalizeModelsUrl("https://api.openai.com/v1")
        )
        assertNull(AiTranslationService.normalizeChatCompletionsUrl("ftp://invalid.example.com"))
    }

    @Test
    fun buildSystemPromptAndPayload_followsIndexAlignedJsonProtocol() {
        val prompt = service.buildSystemPrompt(
            targetLanguage = AiTargetLanguage.ZH_CN,
            trackTitle = "Night Dancer",
            trackArtist = "imase"
        )
        assertTrue(prompt.contains("目标语言：\"简体中文\""))
        assertTrue(prompt.contains("歌曲：\"Night Dancer\""))
        assertTrue(prompt.contains("歌手名：\"imase\""))
        assertTrue(prompt.contains("杜绝翻译腔"))

        val payload = service.buildUserJsonPayload(
            listOf(
                AiTranslationRequestItem(0, "Hello"),
                AiTranslationRequestItem(2, "青い空")
            )
        )
        assertEquals("""{"lyrics":[{"index":0,"src":"Hello"},{"index":2,"src":"青い空"}]}""", payload)
    }

    @Test
    fun parseTranslationResponse_filtersInvalidIndicesDeduplicatesAndSortsAscending() {
        val fenced = """
            ```json
            {
              "translated": [
                {"index": 2, "tran": "蔚蓝的天空"},
                {"index": 0, "tran": "你好"},
                {"index": 0, "tran": "重复应忽略"},
                {"index": 99, "tran": "越界应忽略"},
                {"index": 3, "tran": "   "}
              ]
            }
            ```
        """.trimIndent()
        val parsed = service.parseTranslationResponse(fenced, setOf(0, 2, 3))
        assertNotNull(parsed)
        assertEquals(2, parsed!!.size)
        assertEquals(0, parsed[0].index)
        assertEquals("你好", parsed[0].tran)
        assertEquals(2, parsed[1].index)
        assertEquals("蔚蓝的天空", parsed[1].tran)
    }

    @Test
    fun parseTranslationResponse_acceptsEmptyTranslatedArrayForAlreadyTargetLanguageSongs() {
        val parsed = service.parseTranslationResponse("""{"translated":[]}""", setOf(0, 1))
        assertNotNull(parsed)
        assertTrue(parsed!!.isEmpty())

        val base = LrcLyricParser.parse("[00:05.00]你好世界")
        val applied = service.applyTranslationsToParsedLyrics(base, emptyMap())
        assertEquals(0, applied.translationCount)
        assertTrue(applied.translationsByIndex.isEmpty())
        assertNull(applied.updatedLyrics.lines.first { !it.isInterlude }.translation)
    }

    @Test
    fun partialMissingTranslations_onlyRequestsMissingLinesAndPreservesExistingRubyAndWordTiming() {
        val raw = """
            [ruby:*:生物@1=せいぶつ;生物@2=いきもの]
            [00:05.00]<00:05.00>未知の<00:05.50>生物
            [00:05.00]已有译文
            [00:10.00]<00:10.00>全ての<00:10.60>生物
            [00:15.00]♪
        """.trimIndent()
        val base = LrcLyricParser.parse(raw)
        val firstLyricIdx = base.lines.indexOfFirst { it.plainText == "未知の生物" }
        val secondLyricIdx = base.lines.indexOfFirst { it.plainText == "全ての生物" }

        val candidates = service.collectUntranslatedCandidates(base)
        assertTrue(candidates.hasAnyLyricLine)
        assertEquals(1, candidates.requestItems.size)
        assertEquals(secondLyricIdx, candidates.requestItems[0].index)
        assertEquals("全ての生物", candidates.requestItems[0].src)

        val applied = service.applyTranslationsToParsedLyrics(
            parsedLyrics = base,
            indexToTranslation = mapOf(
                firstLyricIdx to "不该覆盖",
                secondLyricIdx to "世间万物"
            )
        )
        assertEquals(1, applied.translationCount)
        assertEquals("已有译文", applied.updatedLyrics.lines[firstLyricIdx].translation)
        assertEquals("世间万物", applied.updatedLyrics.lines[secondLyricIdx].translation)
        assertTrue(applied.updatedLyrics.lines[secondLyricIdx].isWordTimed)
        assertEquals(listOf("せいぶつ"), applied.updatedLyrics.lines[firstLyricIdx].rubies.map { it.rubyText })
        assertEquals(listOf("いきもの"), applied.updatedLyrics.lines[secondLyricIdx].rubies.map { it.rubyText })

        // Verify local-cache overlay restores identically without overwriting existing translations
        val rehydrated = service.applyCachedTranslations(base, applied.translationsByIndex)
        assertEquals("已有译文", rehydrated.lines[firstLyricIdx].translation)
        assertEquals("世间万物", rehydrated.lines[secondLyricIdx].translation)
    }

    @Test
    fun lyricsFingerprint_changesWhenLyricsOrExistingTranslationsChange() {
        val a = LrcLyricParser.parse("[00:05.00]Hello\n[00:10.00]World")
        val b = LrcLyricParser.parse("[00:05.00]Hello\n[00:05.00]你好\n[00:10.00]World")
        val a2 = LrcLyricParser.parse("[00:05.00]Hello\n[00:10.00]World")

        assertEquals(
            AiTranslationService.computeLyricsFingerprint(a),
            AiTranslationService.computeLyricsFingerprint(a2)
        )
        assertNotEquals(
            AiTranslationService.computeLyricsFingerprint(a),
            AiTranslationService.computeLyricsFingerprint(b)
        )
    }

    @Test
    fun translateParsedLyrics_shortCircuitsWhenAllLinesAlreadyHaveTranslations() {
        val bilingualLrc = """
            [00:10.00]Hello world
            [00:10.00]你好世界
            [00:15.00]Goodbye
            [00:15.00]再见
        """.trimIndent()
        val cfg = AiApiConfig("https://api.openai.com/v1", "sk-test", "gpt-4o-mini")

        val parsedRes = service.translateParsedLyrics(
            LrcLyricParser.parse(bilingualLrc),
            "T",
            "A",
            cfg,
            AiTargetLanguage.ZH_CN
        )
        assertTrue(parsedRes is AiParsedTranslateResult.Failure)
        assertEquals(AiErrorCode.ALREADY_TRANSLATED, (parsedRes as AiParsedTranslateResult.Failure).code)
    }

    @Test
    fun appSettings_effectiveLyricOffsetMs_usesPerTrackOrZeroDefault() {
        val settings = AppSettings(
            trackLyricOffsets = mapOf("content://track/1" to -400, "content://track/2" to 250)
        )
        assertEquals(-400, settings.effectiveLyricOffsetMs("content://track/1"))
        assertEquals(250, settings.effectiveLyricOffsetMs("content://track/2"))
        assertEquals(0, settings.effectiveLyricOffsetMs("content://track/3"))
        assertEquals(0, settings.effectiveLyricOffsetMs(null))
    }

    @Test
    fun appSettings_landscapeDefaults_enableAllExceptFullscreenStatusInfo() {
        val defaults = AppSettings()
        assertTrue(defaults.landscapeVerticalLyricsEnabled)
        assertTrue(defaults.landscapeVerticalCjkEnabled)
        assertTrue(defaults.landscapePhoneImmersiveEnabled)
        assertFalse(defaults.landscapeImmersiveStatusInfoEnabled)
        assertFalse(defaults.lyricFilterCredits)
    }
}
