package com.beyondthebinary.match.ui

import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

object MatchContrast {
    fun ratio(foreground: Color, background: Color): Double {
        val l1 = luminance(foreground)
        val l2 = luminance(background)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    fun assertAccessible() {
        val darkSuccessTint = blend(MatchColors.Success, MatchColors.DarkSurface, 0.18f)
        val lightSuccessTint = blend(MatchColors.Success, MatchColors.LightSurface, 0.18f)
        val darkGoldTint = blend(MatchColors.Gold, MatchColors.DarkSurface, 0.18f)
        val lightGoldTint = blend(MatchColors.LightGold, MatchColors.LightSurface, 0.18f)
        val pairs = listOf(
            "dark body/background" to (MatchColors.DarkText to MatchColors.DarkBackground),
            "dark body/surface" to (MatchColors.DarkText to MatchColors.DarkSurface),
            "dark muted/surface" to (MatchColors.DarkMuted to MatchColors.DarkSurface),
            "dark muted/elevated" to (MatchColors.DarkMuted to MatchColors.DarkElevated),
            "light body/background" to (MatchColors.LightText to MatchColors.LightBackground),
            "light body/surface" to (MatchColors.LightText to MatchColors.LightSurface),
            "light muted/surface" to (MatchColors.LightMuted to MatchColors.LightSurface),
            "light muted/elevated" to (MatchColors.LightMuted to MatchColors.LightElevated),
            "dark primary button" to (MatchColors.LightText to MatchColors.Gold),
            "dark pressed primary button" to (MatchColors.LightText to MatchColors.GoldPressed),
            "light primary button" to (MatchColors.LightText to MatchColors.Gold),
            "light secondary action" to (MatchColors.LightGold to MatchColors.LightSurface),
            "dark gold badge" to (MatchColors.Gold to darkGoldTint),
            "light gold badge" to (MatchColors.LightGoldPressed to lightGoldTint),
            "dark success badge" to (MatchColors.Success to darkSuccessTint),
            "light success badge" to (MatchColors.LightSuccess to lightSuccessTint),
            "dark error text" to (MatchColors.Danger to MatchColors.DarkSurface),
            "light error text" to (Color(0xFFB4232A) to MatchColors.LightSurface)
        )
        val failures = pairs.mapNotNull { (name, pair) ->
            val value = ratio(pair.first, pair.second)
            if (value < 4.5) "$name=$value" else null
        }
        check(failures.isEmpty()) { "The Match contrast requirement failed: ${failures.joinToString()}" }
    }

    private fun blend(foreground: Color, background: Color, alpha: Float): Color = Color(
        red = foreground.red * alpha + background.red * (1f - alpha),
        green = foreground.green * alpha + background.green * (1f - alpha),
        blue = foreground.blue * alpha + background.blue * (1f - alpha),
        alpha = 1f
    )

    private fun luminance(color: Color): Double {
        fun channel(value: Float): Double {
            val c = value.toDouble()
            return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
    }
}
