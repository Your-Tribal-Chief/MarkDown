package dev.markforge.core.designsystem

import dev.markforge.core.designsystem.theme.Palette
import dev.markforge.core.model.ColorMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaletteTest {
    @Test fun chromeTextIsReadableOnBothBackgrounds() {
        assertTrue(ColorMath.contrastRatio(Palette.Ink, Palette.PaperMist) >= 7.0)
        assertTrue(ColorMath.contrastRatio(Palette.InkSoft, Palette.PaperMist) >= 4.5)
        assertTrue(ColorMath.contrastRatio(Palette.NightText, Palette.NightInk) >= 7.0)
        assertTrue(ColorMath.contrastRatio(Palette.NightTextSoft, Palette.NightInk) >= 4.5)
    }

    @Test fun accentIsUsableForLabels() {
        assertTrue(ColorMath.contrastRatio(Palette.SignalBlue, Palette.PaperMist) >= 4.5)
        assertTrue(ColorMath.contrastRatio(Palette.SignalBlueDark, Palette.NightInk) >= 4.5)
    }

    @Test fun meshHasFourDistinctGlowsPerMode() {
        listOf(true, false).forEach { dark ->
            val c = Palette.meshColors(dark)
            assertEquals(4, c.size)
            assertEquals(4, c.toSet().size)
        }
    }

    @Test fun darkGlowsAreDarkerThanLightGlows() {
        val light = Palette.meshColors(false).map(ColorMath::relativeLuminance).average()
        val dark = Palette.meshColors(true).map(ColorMath::relativeLuminance).average()
        assertTrue(dark < light)
    }
}
