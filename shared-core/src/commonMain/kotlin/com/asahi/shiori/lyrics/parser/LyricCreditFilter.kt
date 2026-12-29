package com.asahi.shiori.lyrics.parser

import com.asahi.shiori.lyrics.model.LyricLine
import com.asahi.shiori.lyrics.model.ParsedLyrics

/**
 * Pure JVM filter removing production/staff credit lines and platform copyright notices
 * from parsed lyrics (both LRC and TTML) while preserving real lyrical lines.
 */
object LyricCreditFilter {

    private val LEADING_WRAPPERS = Regex("^[\\s【\\[（(「『《〈—–\\-·•*※]+")

    /**
     * Multi-character credit role labels across Chinese (SC/TC), Japanese, English, and Korean.
     * Supports combined roles such as `词/曲`, `作词/作曲`, `Lyrics & Music`, `Recorded & Mixed by`.
     */
    private const val CJK_MULTI_ROLES =
        "作词|作詞|填词|填詞|词曲|詞曲|词曲编|詞曲編|作曲|编曲|編曲|作编曲|作編曲|" +
            "演唱|原唱|翻唱|主唱|和声编写|和聲編寫|和声|和聲|合声|合聲|伴唱|合唱|人声编辑|人聲編輯|人声|人聲|" +
            "配唱制作人|配唱製作人|配唱|声乐指导|聲樂指導|" +
            "制作人|製作人|执行制作人|執行製作人|联合制作人|聯合製作人|制作|製作|出品人|出品方|出品|监制|監製|统筹|統籌|企划|企劃|策划|策劃|文案|" +
            "录音师|錄音師|录音棚|錄音棚|录音室|錄音室|录音|錄音|" +
            "混音工程师|混音工程師|混音师|混音師|混音棚|混音室|混音|缩混|縮混|" +
            "母带处理|母帶處理|母带工程|母帶工程|母带后期|母帶後期|母带|母帶|后期|後期|" +
            "音频编辑|音頻編輯|修音|编舞|編舞|" +
            "原声吉他|原聲吉他|木吉他|电吉他|電吉他|12弦吉他|吉他|箱琴|贝斯|貝斯|贝司|貝司|架子鼓|打击乐|打擊樂|钢琴|鋼琴|键盘|鍵盤|" +
            "弦乐编写|弦樂編寫|弦乐团|弦樂團|弦乐|弦樂|小提琴|中提琴|大提琴|管弦乐|管弦樂|" +
            "爱尔兰竖琴|愛爾蘭豎琴|竖琴|豎琴|哨音|手风琴|手風琴|曼陀林|布祖基琴|笛子|古筝|古箏|二胡|唢呐|嗩吶|琵琶|萨克斯|薩克斯|小号|小號|合成器|采样|採樣|程序|编程|編程|" +
            "发行方|發行方|发行|發行|版权方|版權方|词曲版权|詞曲版權|录音版权|錄音版權|版权|版權|" +
            "推广|推廣|营销|營銷|宣发|宣發|视觉|視覺|封面设计|封面設計|封面|美工|海报|海報|" +
            "翻译|翻譯|译词|譯詞|校对|校對|制谱|製譜|打轴|打軸|歌词制作|歌詞製作|歌词编辑|歌詞編輯|歌词提供|歌詞提供|歌词来源|歌詞來源|" +
            "特别鸣谢|特別鳴謝|鸣谢|鳴謝|致谢|致謝|" +
            "歌唱|ボーカル|コーラス|演奏|ギター|ベース|ドラム|ピアノ|キーボード|ストリングス|" +
            "ミックス|ミキシング|マスタリング|レコーディング|サウンドプロデュース|プロデューサー|プロデュース|ディレクター|" +
            "イラスト|動画|映像|翻訳|訳詞|歌詞|" +
            "작사|작곡|편곡|노래|보컬|코러스|프로듀서|프로듀싱|믹싱|마스터링|레코딩|기타|베이스|드럼|피아노|키보드|스트링"

    private const val EN_ROLES =
        "lyricist|lyrics|words|music|composer|composed|written|writer|arranger|arranged|arrangement|original|" +
            "vocalist|vocals|vocal|singer|artist|performed|chorus|backing vocals|" +
            "executive producer|executive produce|sound producer|sound produce|co-producer|co-produce|producer|produced|produce|director|" +
            "recording engineer|recording studio|recording|recorded|" +
            "mixing engineer|mixing|mixed|mix|" +
            "mastering engineer|mastering|mastered|master|" +
            "electric guitar|acoustic guitar|guitars?|bass|drums?|percussion|piano|keyboards?|keys|" +
            "strings?|violin|viola|cello|flute|harp|accordion|mandolin|bouzouki|synthesizer|synth|programming|sound engineer|engineer|studio|" +
            "label|publisher|publishing|copyright|distributed|released|artwork|cover|illustration|" +
            "translation|translated|synced|lrc"

    private const val ROLE_JOINER = "(?:\\s*(?:[/／、,&＆·・+]|and)\\s*)"

    // Single-char CJK roles require an explicit colon (or bracketed header) to avoid matching real lyrics.
    private val SINGLE_CHAR_ROLE_REGEX = Regex(
        "^(?:[词詞曲歌唄鼓]|词/曲|詞/曲|词曲|詞曲)\\s*[:：]\\s*.+$"
    )

    // Bracketed CJK/EN roles like 【作词】xxx or [混音] xxx
    private val BRACKETED_ROLE_REGEX = Regex(
        "^[【\\[(（](?:$CJK_MULTI_ROLES|$EN_ROLES|OP|SP|CV)(?:$ROLE_JOINER(?:$CJK_MULTI_ROLES|$EN_ROLES|OP|SP|CV))*[】\\])）]\\s*[:：\\-—]?\\s*.*$",
        RegexOption.IGNORE_CASE
    )

    // Multi-char CJK roles followed by colon / slash / equals / em-dash (or whitespace for explicit staff roles)
    private val CJK_ROLE_LINE_REGEX = Regex(
        "^(?:$CJK_MULTI_ROLES)(?:$ROLE_JOINER(?:$CJK_MULTI_ROLES))*(?:\\s*[:：=—–/／]\\s*.*|\\s+\\S.*)$"
    )

    // English roles followed by `:` / `by` (e.g. "Lyrics & Music: ...", "Written and Produced by ...")
    private val EN_ROLE_LINE_REGEX = Regex(
        "^(?:$EN_ROLES)(?:$ROLE_JOINER(?:$EN_ROLES))*(?:\\s*[:：]\\s*.*|\\s+by\\s+\\S.*)$",
        RegexOption.IGNORE_CASE
    )

    // Publishing / rights codes: OP: ..., SP: ..., OP/SP: ...
    private val OP_SP_REGEX = Regex(
        "^(?:OP|SP|CV)(?:\\s*[/／&＆]\\s*(?:OP|SP|CV))*\\s*[:：]\\s*.*$",
        RegexOption.IGNORE_CASE
    )

    // Section headers like "—— 制作人员 ——" or "Credits"
    private val SECTION_HEADER_REGEX = Regex(
        "^(?:[—–\\-·•*\\s]*)(?:制作人员|製作人員|制作团队|製作團隊|演职员表|演職員表|演职人员|工作人员|工作人員|credits|staff)(?:[—–\\-·•*\\s]*)$",
        RegexOption.IGNORE_CASE
    )

    // Platform & copyright disclaimers commonly embedded in streaming LRC files
    private val DISCLAIMER_REGEX = Regex(
        "(?:未经著作权人许可|未經著作權人許可|未经许可|未經許可|不得翻唱|不得翻录|不得翻錄|不得使用|" +
            "版权所有|版權所有|著作权归|著作權歸|本歌曲来自|歌词由.+提供|歌詞由.+提供|" +
            "腾讯音乐|騰訊音樂|网易云音乐|網易雲音樂|QQ音乐|QQ音樂|酷狗音乐|酷狗音樂|酷我音乐|酷我音樂|咪咕音乐|咪咕音樂|" +
            "all rights reserved|[©℗])",
        RegexOption.IGNORE_CASE
    )

    fun isCreditLine(rawText: String): Boolean {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return false
        if (DISCLAIMER_REGEX.containsMatchIn(trimmed)) return true
        if (SECTION_HEADER_REGEX.matches(trimmed)) return true
        if (BRACKETED_ROLE_REGEX.matches(trimmed)) return true

        val normalized = trimmed.replace(LEADING_WRAPPERS, "").trim()
        if (normalized.isEmpty()) return false

        return SINGLE_CHAR_ROLE_REGEX.matches(normalized) ||
            OP_SP_REGEX.matches(normalized) ||
            CJK_ROLE_LINE_REGEX.matches(normalized) ||
            EN_ROLE_LINE_REGEX.matches(normalized)
    }

    fun filter(parsed: ParsedLyrics): ParsedLyrics {
        if (parsed.isEmpty) return parsed

        val remaining = ArrayList<LyricLine>(parsed.lines.size)
        for (line in parsed.lines) {
            if (line.isInterlude) {
                // Drop pre-existing leading interludes; we re-synthesize cleanly after filtering.
                if (remaining.isNotEmpty() && !remaining.last().isInterlude) {
                    remaining.add(line)
                }
                continue
            }
            if (!isCreditLine(line.plainText)) {
                remaining.add(line)
            }
        }

        // Trim any trailing interludes left behind if outro credits were stripped.
        while (remaining.isNotEmpty() && remaining.last().isInterlude) {
            remaining.removeAt(remaining.lastIndex)
        }

        if (remaining.isEmpty()) return ParsedLyrics.EMPTY
        return ParsedLyrics.fromLines(LrcLyricParser.withIntroInterludeIfNeeded(remaining))
    }
}
