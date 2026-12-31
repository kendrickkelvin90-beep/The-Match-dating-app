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
        val pairs = listOf(
            "dark body" to (MatchColors.DarkText to MatchColors.DarkSurface),
            "dark muted" to (MatchColors.DarkMuted to MatchColors.DarkSurface),
            "light body" to (MatchColors.LightText to MatchColors.LightSurface),
            "light muted" to (MatchColors.LightMuted to MatchColors.LightSurface),
            "dark primary button" to (MatchColors.LightText to MatchColors.Gold),
            "light primary button" to (Color.White to MatchColors.LightGold)
        )
        val failures = pairs.mapNotNull { (name, pair) ->
            val value = ratio(pair.first, pair.second)
            if (value < 4.5) "$name=$value" else null
        }
        check(failures.isEmpty()) { "The Match contrast requirement failed: ${failures.joinToString()}" }
    }

    private fun luminance(color: Color): Double {
        fun channel(value: Float): Double {
            val c = value.toDouble()
            return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
    }
}
