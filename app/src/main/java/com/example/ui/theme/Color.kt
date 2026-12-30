package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Dark Club Neon Palette matching the original web visualizer aesthetic
val ClubBlack = Color(0xFF000000)
val ClubVoid = Color(0xFF050814)
val ClubSurface = Color(0xFF0B0E1A)
val ClubSurfaceVariant = Color(0xFF141828)
val ClubCardGlass = Color(0xD90B0E1A)
val ClubBorder = Color(0x28FFFFFF)

val NeonCyan = Color(0xFF00F0FF)
val NeonMagenta = Color(0xFFFF007F)
val NeonViolet = Color(0xFF7928CA)
val NeonLime = Color(0xFF00FF88)
val NeonYellow = Color(0xFFFFE600)
val NeonOrange = Color(0xFFFF4500)
val NeonSky = Color(0xFF00D4FF)
val NeonWhite = Color(0xFFE0E7FF)

val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xB3E2E8F0)
val TextMuted = Color(0x8094A3B8)

val ClubNeonPaletteHex = listOf(
    "#00f0ff", // Electric Cyan
    "#ff007f", // Neon Magenta
    "#7928ca", // Deep Violet
    "#00ff88", // Acid Lime
    "#ffe600", // Laser Yellow
    "#ff4500", // Neon Orange
    "#00d4ff", // Sky Pulse
    "#e0e7ff", // Radiant White
)

val ClubBackgroundSwatchesHex = listOf(
    "#000000", // Pitch Black
    "#050814", // Deep Midnight
    "#0e0417", // Outrun Purple
    "#010c14", // Deep Abyss
    "#010d05", // Acid Shadow
    "#140208", // Crimson Dark
)

val StrobeColorSwatchesHex = listOf(
    "#ffffff",
    "#00f0ff",
    "#ff007f",
    "#7928ca",
    "#00ff88",
    "#ffe600",
    "#ff4500",
    "#ff1744",
)

fun parseHexColor(hex: String, fallback: Color = ClubBlack): Color {
    return try {
        val clean = hex.trim().removePrefix("#")
        val expanded = if (clean.length == 3) {
            clean.map { "$it$it" }.joinToString("")
        } else {
            clean
        }
        val value = expanded.toLong(16)
        when (expanded.length) {
            6 -> Color((0xFF000000L or value).toInt())
            8 -> Color(value.toInt())
            else -> fallback
        }
    } catch (_: Exception) {
        fallback
    }
}
