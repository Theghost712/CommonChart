package com.example.commonground.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.example.commonground.data.local.ThemeStore

/** True when the app is showing its dark palette (follows the Appearance setting). */
@Composable
fun appIsDark(): Boolean = when (ThemeStore.mode) {
    ThemeStore.DARK -> true
    ThemeStore.LIGHT -> false
    else -> isSystemInDarkTheme()
}

// The appearance palette: brand purple with calm greys, a light and a dark value each.
val appPage: Color @Composable get() = if (appIsDark()) DarkPage else LightPage
val appSurface: Color @Composable get() = if (appIsDark()) DarkSurface else LightSurface
val appTint: Color @Composable get() = if (appIsDark()) DarkAccentSoft else LightAccentSoft
val appInk: Color @Composable get() = if (appIsDark()) DarkInk else LightInk
val appMuted: Color @Composable get() = if (appIsDark()) DarkGreyText else LightGreyText
