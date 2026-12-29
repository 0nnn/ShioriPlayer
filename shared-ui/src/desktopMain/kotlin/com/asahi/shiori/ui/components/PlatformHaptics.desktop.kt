package com.asahi.shiori.ui.components

import androidx.compose.runtime.Composable

private val NoOpHaptic: () -> Unit = {}

@Composable
actual fun rememberPlatformHapticClick(): () -> Unit = NoOpHaptic

@Composable
actual fun rememberPlatformHapticTick(): () -> Unit = NoOpHaptic
