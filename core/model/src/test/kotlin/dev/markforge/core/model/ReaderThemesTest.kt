package dev.markforge.core.model

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderThemesTest {
    @Test fun eightUniquePresets() {
        assertEquals(8, ReaderThemes.all.size)
        assertEquals(8, ReaderThemes.all.map { it.id }.toSet().size)
        assertTrue(ReaderThemes.all.all { it.isBuiltIn })
    }

    @Test fun everyPresetMeetsWcagAaForBodyText() {
        ReaderThemes.all.forEach { t ->
            val ratio = ColorMath.contrastRatio(t.text, t.background)
            assertTrue("${t.name} body contrast $ratio < 4.5", ratio >= 4.5)
            val link = ColorMath.contrastRatio(t.accent, t.background)
            assertTrue("${t.name} link contrast $link < 3.0", link >= 3.0)
        }
    }

    @Test fun darkFlagMatchesBackgroundLuminance() {
        ReaderThemes.all.forEach { t ->
            val dark = ColorMath.relativeLuminance(t.background) < 0.2
            assertEquals(t.name, t.isDark, dark)
        }
    }

    @Test fun themeRoundTripsThroughJson() {
        val custom = ReaderThemes.Nord.copy(id = "mine", name = "আমার থিম", isBuiltIn = false, fontSizeSp = 21f)
        val json = Json.encodeToString(custom)
        assertEquals(custom, Json.decodeFromString<ReaderTheme>(json))
    }

    @Test fun clampKeepsTypographyInSliderRange() {
        val t = ReaderThemes.GitHubClean.copy(fontSizeSp = 99f, lineHeight = 0.5f).clamped()
        assertEquals(ReaderTheme.MAX_FONT_SP, t.fontSizeSp, 0f)
        assertEquals(ReaderTheme.MIN_LINE_HEIGHT, t.lineHeight, 0f)
    }

    @Test fun hexParsing() {
        assertEquals(0xFF2E3440, ColorMath.parseHex("#2E3440"))
        assertEquals(0x802E3440, ColorMath.parseHex("802e3440"))
        assertEquals(null, ColorMath.parseHex("#123"))
        assertEquals("#2E3440", ColorMath.toHex(0xFF2E3440))
    }
}
