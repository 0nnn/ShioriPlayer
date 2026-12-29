package com.asahi.shiori.ui.lyrics

import androidx.compose.ui.text.style.LineBreak

internal actual fun platformLyricLineBreak(lineBalance: Boolean, hasKana: Boolean): LineBreak =
    LineBreak(
        strategy = when {
            lineBalance -> LineBreak.Strategy.Balanced
            hasKana -> LineBreak.Strategy.HighQuality
            else -> LineBreak.Strategy.Simple
        },
        strictness = if (hasKana) LineBreak.Strictness.Normal else LineBreak.Strictness.Default,
        wordBreak = if (hasKana) LineBreak.WordBreak.Phrase else LineBreak.WordBreak.Default
    )
