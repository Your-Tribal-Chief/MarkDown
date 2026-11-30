package dev.markforge.core.designsystem

import dev.markforge.core.model.ColorContrast
import dev.markforge.core.model.ReaderThemePresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every built-in reading theme must be comfortably readable. */
class PresetContrastTest {
    @Test fun bodyTextMeetsWcagAAA() {
        ReaderThemePresets.all.forEach { t ->
            val ratio = ColorContrast.contrastRatio(t.colors.text, t.colors.background)
            assertTrue("${t.id} text contrast $ratio", ratio >= 7.0)
        }
    }

    @Test fun codeBlocksStayReadable() {
        ReaderThemePresets.all.forEach { t ->
            val ratio = ColorContrast.contrastRatio(t.colors.text, t.colors.codeBackground)
            assertTrue("${t.id} code contrast $ratio", ratio >= 7.0)
        }
    }

    @Test fun linksAndHeadingsMeetWcagAA() {
        ReaderThemePresets.all.forEach { t ->
            assertTrue("${t.id} accent", ColorContrast.contrastRatio(t.colors.accent, t.colors.background) >= 4.5)
            assertTrue("${t.id} heading", ColorContrast.contrastRatio(t.colors.heading, t.colors.background) >= 4.5)
        }
    }

    @Test fun darkFlagMatchesBackground() {
        ReaderThemePresets.all.forEach { t ->
            val dark = ColorContrast.relativeLuminance(t.colors.background) < 0.2
            assertEquals("${t.id} isDark flag", dark, t.isDark)
        }
    }
}
