package com.beyondthebinary.match.ui

import com.beyondthebinary.match.R

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object MatchColors {
    val BrandRed = Color(0xFFE0143C)
    val BrandPink = Color(0xFFFF2E93)
    val FieldSurface = Color(0xFF0E0C0D)
    val FieldBorder = Color(0xFF2C2628)
    val FieldFocus = Color(0xFFFF2E93)
    val DarkBackground = Color(0xFF000000)
    val DarkSurface = Color(0xFF0E0C0D)
    val DarkElevated = Color(0xFF0E0C0D)
    val Gold = Color(0xFFFF2E93)
    val GoldPressed = Color(0xFFE0143C)
    val DarkText = Color(0xFFFFFFFF)
    val DarkMuted = Color(0xFFBDB6B8)
    val Danger = Color(0xFFFF2E93)
    val Success = Color(0xFFFF2E93)
    val LightSuccess = Color(0xFFFF2E93)
    val LightBackground = Color(0xFF000000)
    val LightSurface = Color(0xFF000000)
    val LightElevated = Color(0xFF000000)
    val LightText = Color(0xFFFFFFFF)
    val LightMuted = Color(0xFFFFFFFF)
    val LightGold = Color(0xFFFF2E93)
    val LightGoldPressed = Color(0xFFE0143C)
}

private val InterFontFamily = FontFamily(
    Font(R.font.inter_variable, FontWeight.Normal),
    Font(R.font.inter_variable, FontWeight.Medium),
    Font(R.font.inter_variable, FontWeight.SemiBold),
    Font(R.font.inter_variable, FontWeight.Bold),
    Font(R.font.inter_variable, FontWeight.ExtraBold)
)

private val MatchTypography = Typography(
    displayLarge = TextStyle(fontFamily = InterFontFamily, fontSize = 34.sp, fontWeight = FontWeight.Bold, lineHeight = 40.sp),
    headlineLarge = TextStyle(fontFamily = InterFontFamily, fontSize = 28.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp),
    titleLarge = TextStyle(fontFamily = InterFontFamily, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, lineHeight = 26.sp),
    bodyLarge = TextStyle(fontFamily = InterFontFamily, fontSize = 16.sp, fontWeight = FontWeight.Normal, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = InterFontFamily, fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = InterFontFamily, fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp),
    labelLarge = TextStyle(fontFamily = InterFontFamily, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = InterFontFamily, fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 18.sp),
    labelSmall = TextStyle(fontFamily = InterFontFamily, fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 18.sp)
)

@Composable
@Composable
fun MatchOutlinedTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = MatchColors.FieldSurface,
    unfocusedContainerColor = MatchColors.FieldSurface,
    disabledContainerColor = MatchColors.FieldSurface,
    focusedTextColor = MatchColors.DarkText,
    unfocusedTextColor = MatchColors.DarkText,
    disabledTextColor = MatchColors.DarkMuted,
    cursorColor = MatchColors.FieldFocus,
    focusedBorderColor = MatchColors.FieldFocus,
    unfocusedBorderColor = MatchColors.FieldBorder,
    focusedLabelColor = MatchColors.FieldFocus,
    unfocusedLabelColor = MatchColors.DarkMuted,
    focusedPlaceholderColor = MatchColors.DarkMuted,
    unfocusedPlaceholderColor = MatchColors.DarkMuted
)

fun MatchTheme(darkTheme: Boolean = true, content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = MatchColors.Gold, onPrimary = Color.White,
        primaryContainer = MatchColors.DarkSurface, onPrimaryContainer = Color.White,
        secondary = MatchColors.Gold, onSecondary = Color.White,
        background = MatchColors.DarkBackground, onBackground = Color.White,
        surface = MatchColors.DarkSurface, onSurface = Color.White,
        surfaceVariant = MatchColors.DarkElevated, onSurfaceVariant = MatchColors.DarkMuted,
        outline = MatchColors.FieldBorder, error = MatchColors.BrandRed, onError = Color.White
    )
    MaterialTheme(colorScheme = scheme, typography = MatchTypography, shapes = Shapes(), content = content)
}
