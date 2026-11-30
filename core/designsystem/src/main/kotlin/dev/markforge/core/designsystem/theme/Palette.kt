package dev.markforge.core.designsystem.theme

import androidx.compose.ui.graphics.Color

/**
 * MarkForge chrome palette. The backdrop is an "ink and aurora" mesh: deep ink
 * with mint, periwinkle and rose glows, so frosted glass has colour to refract.
 */
object Palette {
    // Light
    const val PaperMist = 0xFFEEF2F8
    const val Ink = 0xFF141A2E
    const val InkSoft = 0xFF4A5168
    const val SignalBlue = 0xFF2560E0
    const val GlowMint = 0xFF8FE3D1
    const val GlowPeriwinkle = 0xFFA9B8FF
    const val GlowRose = 0xFFF7B6CF
    const val GlowAmber = 0xFFFFE2A0

    // Dark
    const val NightInk = 0xFF0B0F1C
    const val NightText = 0xFFE6EAF4
    const val NightTextSoft = 0xFF9AA3BA
    const val SignalBlueDark = 0xFF8CB0FF
    const val NightMint = 0xFF1E6B62
    const val NightPeriwinkle = 0xFF3346A8
    const val NightRose = 0xFF7A2F5A
    const val NightAmber = 0xFF6A4E16

    fun meshColors(dark: Boolean): List<Long> = if (dark) {
        listOf(NightMint, NightPeriwinkle, NightRose, NightAmber)
    } else {
        listOf(GlowMint, GlowPeriwinkle, GlowRose, GlowAmber)
    }
}

internal fun Long.toColor() = Color(this.toInt())
