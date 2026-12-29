package com.asahi.shiori.ui.components

import androidx.compose.runtime.Composable

@Composable
expect fun rememberPlatformHapticClick(): () -> Unit

@Composable
expect fun rememberPlatformHapticTick(): () -> Unit
