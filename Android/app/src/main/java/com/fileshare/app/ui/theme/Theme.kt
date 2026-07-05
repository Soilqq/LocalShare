package com.fileshare.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val PinterestRed = Color(0xFFE60023)
val PinterestRedHover = Color(0xFFC8001F)

private val LightColors = lightColorScheme(
    primary = PinterestRed,
    onPrimary = Color.White,
    background = Color(0xFFFFFFFF),
    surface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFFF0F0F0),
    onBackground = Color(0xFF1A1A1A),
    onSurface = Color(0xFF1A1A1A),
    outline = Color(0xFFE5E5E5)
)

private val DarkColors = darkColorScheme(
    primary = PinterestRed,
    onPrimary = Color.White,
    background = Color(0xFF121212),
    surface = Color(0xFF1E1E1E),
    surfaceVariant = Color(0xFF242424),
    onBackground = Color(0xFFF2F2F2),
    onSurface = Color(0xFFF2F2F2),
    outline = Color(0xFF333333)
)

// themeMode: "Light" | "Dark" | "System"
@Composable
fun FileShareTheme(themeMode: String, content: @Composable () -> Unit) {
    val useDark = when (themeMode) {
        "Dark" -> true
        "Light" -> false
        else -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (useDark) DarkColors else LightColors,
        content = content
    )
}
