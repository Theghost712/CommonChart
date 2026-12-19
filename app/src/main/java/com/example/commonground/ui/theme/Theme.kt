package com.example.commonground.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.example.commonground.data.local.ThemeStore

// The brand purple drives every accent — buttons, bubbles, the send button — in both modes.
private val DarkColorScheme = darkColorScheme(
    primary = DarkAccent,
    onPrimary = LightInk,
    primaryContainer = DarkMyBubble,
    onPrimaryContainer = DarkMyBubbleInk,
    secondary = DarkAccent,
    onSecondary = LightInk,
    secondaryContainer = DarkAccentSoft,
    onSecondaryContainer = DarkOnAccentSoft,
    tertiary = DarkAccent,
    background = DarkPage,
    onBackground = DarkInk,
    surface = DarkSurface,
    onSurface = DarkInk,
    surfaceVariant = DarkTheirBubble,
    onSurfaceVariant = DarkInk,
    error = BrandDangerDark,
    onError = LightInk,
    outline = DarkDivider,
    outlineVariant = DarkDivider
)

private val LightColorScheme = lightColorScheme(
    primary = LightAccent,
    onPrimary = LightSurface,
    primaryContainer = LightMyBubble,
    onPrimaryContainer = LightMyBubbleInk,
    secondary = LightAccent,
    onSecondary = LightSurface,
    secondaryContainer = LightAccentSoft,
    onSecondaryContainer = LightOnAccentSoft,
    tertiary = LightAccent,
    background = LightPage,
    onBackground = LightInk,
    surface = LightSurface,
    onSurface = LightInk,
    surfaceVariant = LightTheirBubble,
    onSurfaceVariant = LightInk,
    error = BrandDanger,
    onError = LightSurface,
    outline = LightDivider,
    outlineVariant = LightDivider
)

/** Light or dark, from the user's Appearance choice; "System" follows the phone. */
@Composable
private fun resolveDarkTheme(): Boolean = when (ThemeStore.mode) {
    ThemeStore.DARK -> true
    ThemeStore.LIGHT -> false
    else -> isSystemInDarkTheme()
}

@Composable
fun CommonGroundTheme(
    darkTheme: Boolean = resolveDarkTheme(),
    // The brand purple is the whole point of this palette, so the phone's wallpaper colors are
    // off by default. A caller can still opt in to dynamic color.
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
