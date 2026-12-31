package com.beyondthebinary.match.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object MatchColors {
    val DarkBackground = Color(0xFF0B0A0A)
    val DarkSurface = Color(0xFF151312)
    val DarkElevated = Color(0xFF1E1B18)
    val Gold = Color(0xFFC9A24B)
    val GoldPressed = Color(0xFFB08A33)
    val DarkText = Color(0xFFF4EEE2)
    val DarkMuted = Color(0xFFB9AE9A)
    val Danger = Color(0xFFE5484D)
    val Success = Color(0xFF3DBB7A)
    val LightSuccess = Color(0xFF176B43)
    val LightBackground = Color(0xFFF7F2E8)
    val LightSurface = Color(0xFFFFFCF5)
    val LightElevated = Color(0xFFEFE7D8)
    val LightText = Color(0xFF1E1A14)
    val LightMuted = Color(0xFF625847)
    val LightGold = Color(0xFF80601D)
    val LightGoldPressed = Color(0xFF6D5018)
}

private val MatchTypography = Typography(
    displayLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 34.sp, fontWeight = FontWeight.Bold, lineHeight = 40.sp),
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 28.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, lineHeight = 26.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 16.sp, fontWeight = FontWeight.Normal, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 12.sp, fontWeight = FontWeight.Normal, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 18.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 12.sp, fontWeight = FontWeight.Normal, lineHeight = 16.sp)
)

@Composable
fun MatchTheme(darkTheme: Boolean = true, content: @Composable () -> Unit) {
    val scheme = if (darkTheme) darkColorScheme(
        primary = MatchColors.Gold, onPrimary = MatchColors.LightText,
        primaryContainer = MatchColors.DarkElevated, onPrimaryContainer = MatchColors.DarkText,
        secondary = MatchColors.Gold, onSecondary = MatchColors.LightText,
        background = MatchColors.DarkBackground, onBackground = MatchColors.DarkText,
        surface = MatchColors.DarkSurface, onSurface = MatchColors.DarkText,
        surfaceVariant = MatchColors.DarkElevated, onSurfaceVariant = MatchColors.DarkMuted,
        outline = MatchColors.Gold, error = MatchColors.Danger, onError = Color.White
    ) else lightColorScheme(
        primary = MatchColors.LightGold, onPrimary = Color.White,
        primaryContainer = MatchColors.LightElevated, onPrimaryContainer = MatchColors.LightText,
        secondary = MatchColors.LightGold, onSecondary = Color.White,
        background = MatchColors.LightBackground, onBackground = MatchColors.LightText,
        surface = MatchColors.LightSurface, onSurface = MatchColors.LightText,
        surfaceVariant = MatchColors.LightElevated, onSurfaceVariant = MatchColors.LightMuted,
        outline = MatchColors.LightGold, error = Color(0xFFB4232A), onError = Color.White
    )
    MaterialTheme(colorScheme = scheme, typography = MatchTypography, shapes = Shapes(), content = content)
}
