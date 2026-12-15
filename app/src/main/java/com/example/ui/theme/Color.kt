package com.example.ui.theme

import androidx.compose.ui.graphics.Color

val ObsidianBase = Color(0xFF0A0C12)
val ObsidianSurface = Color(0xFF111520)
val ObsidianContainer = Color(0xFF171C2B)
val ObsidianContainerHigh = Color(0xFF1F263A)
val ObsidianBorder = Color(0xFF2B344D)

val TextPrimary = Color(0xFFF3F6FC)
val TextSecondary = Color(0xFF9BA5BE)
val TextMuted = Color(0xFF66708A)

val StatusEmerald = Color(0xFF10B981)
val StatusAmber = Color(0xFFF59E0B)
val StatusCrimson = Color(0xFFEF4444)

enum class AccentTheme(
    val id: String,
    val label: String,
    val primary: Color,
    val secondary: Color,
    val glow: Color
) {
    CYAN(
        id = "cyan",
        label = "Velocity Cyan",
        primary = Color(0xFF00E5FF),
        secondary = Color(0xFF38BDF8),
        glow = Color(0x4000E5FF)
    ),
    EMERALD(
        id = "emerald",
        label = "Emerald Creeper",
        primary = Color(0xFF10B981),
        secondary = Color(0xFF34D399),
        glow = Color(0x4010B981)
    ),
    VIOLET(
        id = "violet",
        label = "End Crystal",
        primary = Color(0xFFA855F7),
        secondary = Color(0xFFC084FC),
        glow = Color(0x40A855F7)
    ),
    CRIMSON(
        id = "crimson",
        label = "Nether Core",
        primary = Color(0xFFF43F5E),
        secondary = Color(0xFFFB7185),
        glow = Color(0x40F43F5E)
    );

    companion object {
        fun fromId(id: String): AccentTheme =
            entries.firstOrNull { it.id == id } ?: CYAN
    }
}
