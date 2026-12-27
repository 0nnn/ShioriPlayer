package com.asahi.shiori.ui.lyrics

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.asahi.shiori.domain.model.LyricWeight
import com.asahi.shiori.lyrics.parser.JapaneseLineBreakHelper

@Immutable
data class LyricStyleConfig(
    val fontSizeSp: Float = 30.5f,
    val weight: LyricWeight = LyricWeight.EXTRA_BOLD,
    val lineBalance: Boolean = false,
    val showFurigana: Boolean = true,
    val showTranslation: Boolean = true,
    val smartWordByWord: Boolean = false,
    val blurEnabled: Boolean = false
)

fun LyricWeight.toFontWeight(): FontWeight = when (this) {
    LyricWeight.THIN -> FontWeight.Thin
    LyricWeight.EXTRA_LIGHT -> FontWeight.ExtraLight
    LyricWeight.LIGHT -> FontWeight.Light
    LyricWeight.REGULAR -> FontWeight.Normal
    LyricWeight.MEDIUM -> FontWeight.Medium
    LyricWeight.SEMI_BOLD -> FontWeight.SemiBold
    LyricWeight.BOLD -> FontWeight.Bold
    LyricWeight.EXTRA_BOLD -> FontWeight.ExtraBold
    LyricWeight.BLACK -> FontWeight.Black
}

fun buildLyricMainTextStyle(
    fontSizeSp: Float,
    weight: LyricWeight,
    lineBalance: Boolean
): TextStyle {
    val clampedSize = fontSizeSp.coerceIn(18f, 44f)
    return TextStyle(
        fontSize = clampedSize.sp,
        lineHeight = (clampedSize * 1.24f).sp,
        fontFamily = FontFamily.Default,
        fontWeight = weight.toFontWeight(),
        letterSpacing = 0.05.sp,
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.None
        ),
        lineBreak = LineBreak(
            strategy = if (lineBalance) LineBreak.Strategy.Balanced else LineBreak.Strategy.Simple,
            strictness = LineBreak.Strictness.Default,
            wordBreak = LineBreak.WordBreak.Default
        )
    )
}

/**
 * Exact `v1.2.14` furigana metrics; weight strictly mirrors the main lyric weight.
 */
fun buildLyricRubyTextStyle(mainStyle: TextStyle): TextStyle {
    return mainStyle.copy(
        fontSize = (mainStyle.fontSize.value * 0.34f).sp,
        lineHeight = (mainStyle.fontSize.value * 0.38f).sp,
        fontFamily = mainStyle.fontFamily,
        fontWeight = mainStyle.fontWeight,
        letterSpacing = 0.sp,
        textAlign = TextAlign.Start
    )
}

/**
 * Applies Japanese-aware line breaking when kana is present, preserving Balanced
 * strategy when enabled by the user.
 */
fun applySmartLineBreak(
    style: TextStyle,
    plainText: String,
    lineBalance: Boolean
): TextStyle {
    val hasKana = JapaneseLineBreakHelper.containsJapaneseKana(plainText)
    return style.copy(
        lineBreak = LineBreak(
            strategy = when {
                lineBalance -> LineBreak.Strategy.Balanced
                hasKana -> LineBreak.Strategy.HighQuality
                else -> LineBreak.Strategy.Simple
            },
            strictness = if (hasKana) LineBreak.Strictness.Normal else LineBreak.Strictness.Default,
            wordBreak = if (hasKana) LineBreak.WordBreak.Phrase else LineBreak.WordBreak.Default
        )
    )
}
