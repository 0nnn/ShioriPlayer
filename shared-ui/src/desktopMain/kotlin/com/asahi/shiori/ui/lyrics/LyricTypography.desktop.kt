package com.asahi.shiori.ui.lyrics

import androidx.compose.ui.text.style.LineBreak

internal actual fun platformLyricLineBreak(lineBalance: Boolean, hasKana: Boolean): LineBreak =
    if (lineBalance) LineBreak.Heading else LineBreak.Paragraph
