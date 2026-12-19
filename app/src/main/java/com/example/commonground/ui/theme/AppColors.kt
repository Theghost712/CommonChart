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

// Each value keeps the existing light look and adds a matching dark one.
val appPage: Color @Composable get() = if (appIsDark()) Color(0xFF111118) else Color(0xFFF7F7FB)
val appSurface: Color @Composable get() = if (appIsDark()) Color(0xFF1C1C26) else Color.White
val appTint: Color @Composable get() = if (appIsDark()) Color(0xFF26263A) else Color(0xFFF6F5FB)
val appInk: Color @Composable get() = if (appIsDark()) Color(0xFFECECF4) else Color(0xFF202033)
val appMuted: Color @Composable get() = if (appIsDark()) Color(0xFFA3A3B8) else Color(0xFF85859A)
