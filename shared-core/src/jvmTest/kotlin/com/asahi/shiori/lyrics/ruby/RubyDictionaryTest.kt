package com.asahi.shiori.lyrics.ruby

import com.asahi.shiori.lyrics.model.LyricLine
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.lyrics.model.RubySpan
import com.asahi.shiori.lyrics.parser.FuriganaParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RubyDictionaryTest {

    @Test
    fun minHashMatchesPythonGoldenVectorBitForBit() {
        val lines = listOf(
            "青い空を見上げた",
            "静かな夜の海で",
            "爱と梦の境界线を越えて"
        )
        val sig = LyricsMinHash.compute(lines)
        assertNotNull(sig)
        val hex = LyricsMinHash.encodeHex(sig!!)
        assertEquals(
            "20818c6d221293650840335c090ae01a0401c28d07fa1e4a182d866604af2334" +
                "036acd4e01abfd8702e640a50080a11807e97b7911237ef0070ae33308a694e7" +
                "0b9a9f3402b0e44c109ec3c003a7975e096ce7470e782b7204f7ba86064fb7f3" +
                "053608a610a0a3a2103961c6198eb448026dac1d04b8004609440560081d50f2",
            hex
        )
        val decoded = LyricsMinHash.decodeHex(hex)
        assertNotNull(decoded)
        assertEquals(1.0f, LyricsMinHash.jaccardSimilarity(sig, decoded!!), 0.0001f)
    }

    @Test
    fun minHashIgnoresChineseOnlyLinesAndNormalizesSimplifiedKanji() {
        val jpLines = listOf(
            "青い空を見上げた",
            "愛と夢の境界線を越えて",
            "静かな夜の海で"
        )
        val scWithTranslation = listOf(
            "青い空を见上げた",
            "仰望湛蓝的天空",
            "爱と梦の境界线を越えて",
            "跨越爱与梦的边界线",
            "静かな夜の海で"
        )
        val sigJp = LyricsMinHash.compute(jpLines)!!
        val sigSc = LyricsMinHash.compute(scWithTranslation)!!
        assertEquals(1.0f, LyricsMinHash.jaccardSimilarity(sigJp, sigSc), 0.0001f)
    }

    @Test
    fun cjkVariantFolderProtectsAmbiguousSingleCharsAndMatchesMultiCharWords() {
        // Single-char folding must NOT fold ambiguous chars like 叶/后/发
        assertEquals("叶", CjkVariantFolder.foldLengthPreserving("叶", allowAmbiguousMultiChar = false))
        assertEquals("后", CjkVariantFolder.foldLengthPreserving("后", allowAmbiguousMultiChar = false))
        assertEquals("发", CjkVariantFolder.foldLengthPreserving("发", allowAmbiguousMultiChar = false))

        // Multi-char folding bridges SC <-> Japanese Shinjitai safely
        val resolver = FuriganaParser.createGlobalRubyResolver(
            listOf(
                "出発=しゅっぱつ",
                "頭髪=とうはつ",
                "落葉=らくよう",
                "境界線=きょうかいせん"
            )
        )!!
        val spans = resolver.resolveForLine("出发と头发と落叶の境界线")
        assertEquals(4, spans.size)
        assertEquals(RubySpan(0, 1, "しゅっぱつ"), spans[0])
        assertEquals(RubySpan(3, 4, "とうはつ"), spans[1])
        assertEquals(RubySpan(6, 7, "らくよう"), spans[2])
        assertEquals(RubySpan(9, 11, "きょうかいせん"), spans[3])
    }

    @Test
    fun contextAnchoredRulesAnnotateOnlyTargetAndPrioritizeOverFallback() {
        val resolver = FuriganaParser.createGlobalRubyResolver(
            listOf(
                "生物=いきもの",
                "(この)生物(は)=せいぶつ",
                "青(い)=あお"
            )
        )!!

        val line1 = "この生物は青い"
        val spans1 = resolver.resolveForLine(line1)
        assertEquals(2, spans1.size)
        // Only "生物" (indices 2..3) receives "せいぶつ", NOT "この" or "は"
        assertEquals(RubySpan(2, 3, "せいぶつ"), spans1[0])
        // Only "青" (index 5..5) receives "あお", NOT "い"
        assertEquals(RubySpan(5, 5, "あお"), spans1[1])

        val line2 = "小さな生物と青空"
        val spans2 = resolver.resolveForLine(line2)
        assertEquals(1, spans2.size)
        // Unanchored fallback matches "生物" -> "いきもの"; "青空" does NOT match "青(い)"
        assertEquals(RubySpan(3, 4, "いきもの"), spans2[0])
    }

    @Test
    fun contextAnchoredRulesSupportEscapesFullWidthParensAndOccurrenceSelectors() {
        val resolver = FuriganaParser.createGlobalRubyResolver(
            listOf(
                """\(世界\)=せかい""",
                "（仮）=かり",
                "(この)生物@1=せいぶつ",
                "(この)生物@2=いきもの"
            )
        )!!

        val line1 = "(世界)と（仮）とこの生物"
        val spans1 = resolver.resolveForLine(line1)
        assertEquals(3, spans1.size)
        assertEquals(RubySpan(0, 3, "せかい"), spans1[0])
        assertEquals(RubySpan(5, 7, "かり"), spans1[1])
        assertEquals(RubySpan(11, 12, "せいぶつ"), spans1[2])

        val line2 = "もう一度この生物を見る"
        val spans2 = resolver.resolveForLine(line2)
        assertEquals(1, spans2.size)
        assertEquals(RubySpan(6, 7, "いきもの"), spans2[0])
    }

    @Test
    fun rubyDictParserParsesIndexSongRulesAndBackendResponse() {
        val indexJson = """
            {
              "schemaVersion": 1,
              "generatedAt": "2026-12-26T00:00:00Z",
              "songs": [
                {
                  "id": "yoasobi-gunjou",
                  "path": "songs/yoasobi-gunjou.txt",
                  "title": "群青",
                  "titleKeys": ["群青", "gunjou"],
                  "artist": "YOASOBI",
                  "artistKey": "yoasobi",
                  "durationSec": 248,
                  "minhash": null,
                  "ruleCount": 2
                }
              ]
            }
        """.trimIndent()
        val parsed = RubyDictParser.parseIndexJson(indexJson)
        assertNotNull(parsed)
        assertEquals(1, parsed!!.songs.size)
        assertEquals("yoasobi-gunjou", parsed.songs[0].id)
        assertEquals(248, parsed.songs[0].durationSec)

        val rules = RubyDictParser.parseRuleLines(
            """
            # title: 群青
            # artist: YOASOBI
            知(らず)=し
            群青=ぐんじょう
            """.trimIndent()
        )
        assertEquals(listOf("知(らず)=し", "群青=ぐんじょう"), rules)

        val backend = RubyDictParser.parseBackendResponse(
            """{"songId":"yoasobi-gunjou","rules":["群青=ぐんじょう"]}"""
        )
        assertNotNull(backend)
        assertEquals("yoasobi-gunjou", backend!!.songId)
        assertEquals(listOf("群青=ぐんじょう"), backend.rules)
    }

    @Test
    fun rubyDictMatcherMatchesViaMinHashEvenWithTranslatedTitleAndSimplifiedKanji() {
        val jpLyrics = listOf(
            "沈むように溶けてゆくように",
            "二人だけの空が広がる夜に",
            "騒がしい日々に笑えない君に",
            "思い付く限り眩しい明日を"
        )
        val scLyrics = listOf(
            "沈むように溶けてゆくように",
            "二人だけの空が广がる夜に",
            "骚がしい日々に笑えない君に",
            "思い付く限り眩しい明日を"
        )
        val entrySigHex = LyricsMinHash.encodeHex(LyricsMinHash.compute(jpLyrics)!!)
        val index = RubyDictIndex(
            schemaVersion = 1,
            generatedAt = "",
            songs = listOf(
                RubyDictIndexEntry(
                    id = "yoasobi-yoru-ni-kakeru",
                    path = "songs/yoasobi-yoru-ni-kakeru.txt",
                    title = "夜に駆ける",
                    titleKeys = listOf("夜に駆ける"),
                    artist = "YOASOBI",
                    artistKey = "yoasobi",
                    durationSec = 261,
                    minhashHex = entrySigHex,
                    ruleCount = 20
                )
            )
        )

        val scSig = LyricsMinHash.compute(scLyrics)
        val matched = RubyDictMatcher.findBestCandidate(
            index = index,
            title = "奔向夜晚",
            artist = "Unknown",
            durationSec = 263,
            lyricMinHash = scSig
        )
        assertEquals("yoasobi-yoru-ni-kakeru", matched?.id)

        // Duration delta > 8s must reject
        val rejected = RubyDictMatcher.findBestCandidate(
            index = index,
            title = "奔向夜晚",
            artist = "Unknown",
            durationSec = 300,
            lyricMinHash = scSig
        )
        assertNull(rejected)
    }

    @Test
    fun rubyDictMatcherFallsBackToMetadataWhenIndexHasNoMinHash() {
        val index = RubyDictIndex(
            schemaVersion = 1,
            generatedAt = "",
            songs = listOf(
                RubyDictIndexEntry(
                    id = "yoasobi-gunjou",
                    path = "songs/yoasobi-gunjou.txt",
                    title = "群青",
                    titleKeys = listOf("群青", "gunjou"),
                    artist = "YOASOBI",
                    artistKey = "yoasobi",
                    durationSec = 248,
                    minhashHex = null,
                    ruleCount = 45
                )
            )
        )

        val matchedByArtist = RubyDictMatcher.findBestCandidate(
            index = index,
            title = "群青",
            artist = "YOASOBI",
            durationSec = null,
            lyricMinHash = null
        )
        assertEquals("yoasobi-gunjou", matchedByArtist?.id)

        val rejectedUnrelated = RubyDictMatcher.findBestCandidate(
            index = index,
            title = "群青",
            artist = "Other Artist",
            durationSec = 180,
            lyricMinHash = null
        )
        assertNull(rejectedUnrelated)
    }

    @Test
    fun applyRulesWithVerificationRejectsFalsePositiveAndPreservesExistingRubies() {
        val existing = RubySpan(0, 1, "ぐんじょう")
        val lyrics = ParsedLyrics.fromLines(
            listOf(
                LyricLine(
                    startMs = 0L,
                    endMs = 3000L,
                    plainText = "群青の空に響く声",
                    rubies = listOf(existing)
                ),
                LyricLine(
                    startMs = 3000L,
                    endMs = 6000L,
                    plainText = "好きなことを続けること"
                )
            )
        )

        // Unrelated rules (0 or 1 hit when rules.size >= 2) must be rejected
        val rejected = RubyDictMatcher.applyRulesWithVerification(
            lyrics = lyrics,
            rules = listOf("空=そら", "宇宙=うちゅう", "銀河=ぎんが")
        )
        assertNull(rejected)

        // Valid rules (>= 2 hits) apply without overwriting existing RubySpan on "群青"
        val applied = RubyDictMatcher.applyRulesWithVerification(
            lyrics = lyrics,
            rules = listOf(
                "群青=あお",
                "空=そら",
                "響(く)=ひび",
                "声=こえ",
                "好(き)=す"
            )
        )
        assertNotNull(applied)
        assertTrue(applied!!.hasRuby)
        val line0Rubies = applied.lines[0].rubies
        assertTrue(line0Rubies.contains(existing))
        assertFalse(line0Rubies.any { it.rubyText == "あお" })
        assertTrue(line0Rubies.any { it == RubySpan(3, 3, "そら") })
        assertTrue(line0Rubies.any { it == RubySpan(5, 5, "ひび") })
        assertTrue(line0Rubies.any { it == RubySpan(7, 7, "こえ") })
        assertEquals(listOf(RubySpan(0, 0, "す")), applied.lines[1].rubies)
    }

    @Test
    fun hasUnannotatedKanjiSkipsFullyAnnotatedAndCreditOnlyLines() {
        val fullyAnnotated = ParsedLyrics.fromLines(
            listOf(
                LyricLine(0L, 1000L, "作詞：Ayase"),
                LyricLine(
                    1000L,
                    4000L,
                    "青い空",
                    rubies = listOf(RubySpan(0, 0, "あお"), RubySpan(2, 2, "そら"))
                )
            )
        )
        assertFalse(RubyDictMatcher.hasUnannotatedKanji(fullyAnnotated))

        val partiallyAnnotated = ParsedLyrics.fromLines(
            listOf(
                LyricLine(
                    1000L,
                    4000L,
                    "青い空",
                    rubies = listOf(RubySpan(0, 0, "あお"))
                )
            )
        )
        assertTrue(RubyDictMatcher.hasUnannotatedKanji(partiallyAnnotated))
    }
}
