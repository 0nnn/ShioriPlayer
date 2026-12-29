package com.asahi.shiori.ui.strings

import java.util.Locale

actual fun currentPlatformLanguageTag(): String = Locale.getDefault().toLanguageTag()
