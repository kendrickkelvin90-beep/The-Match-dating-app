package com.beyondthebinary.match.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun MatchTheme(content: @Composable () -> Unit) {
    val gold = Color(0xFFC9A24B)
    val colors = if (isSystemInDarkTheme()) {
        darkColorScheme(
            primary = gold,
            onPrimary = Color(0xFF17130A),
            background = Color(0xFF101014),
            onBackground = Color(0xFFF6F1E8),
            surface = Color(0xFF19191F),
            onSurface = Color(0xFFF6F1E8),
            secondary = Color(0xFFE8D4A2)
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF8A671F),
            onPrimary = Color.White,
            background = Color(0xFFFAF8F3),
            onBackground = Color(0xFF201D17),
            surface = Color.White,
            onSurface = Color(0xFF201D17),
            secondary = gold
        )
    }
    MaterialTheme(colorScheme = colors, content = content)
}
