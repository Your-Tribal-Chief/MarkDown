package dev.markforge.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderThemeTest {
    @Test fun allEightPresetsExistWithUniqueIds() {
        assertEquals(8, ReaderThemePresets.all.size)
        assertEquals(8, ReaderThemePresets.all.map { it.id }.toSet().size)
        assertTrue(ReaderThemePresets.all.all { it.builtIn })
    }

    @Test fun themeSerializationRoundTrip() {
        val custom = ReaderThemePresets.Nord.copy(
            id = "user_1", name = "বাংলা Night", builtIn = false,
            typography = ReaderTypography(font = ReaderFont.NOTO_SANS_BENGALI, fontSizeSp = 20f),
        )
        val decoded = ThemeCodec.decodeTheme(ThemeCodec.encodeTheme(custom))
        assertEquals(custom, decoded)
    }

    @Test fun decodedTypographyIsClamped() {
        val raw = ThemeCodec.encodeTheme(
            ReaderThemePresets.GitHubClean.copy(typography = ReaderTypography(fontSizeSp = 99f, lineHeight = 0.1f)),
        )
        val t = ThemeCodec.decodeTheme(raw)
        assertNotNull(t)
        assertEquals(28f, t!!.typography.fontSizeSp, 0f)
        assertEquals(1.2f, t.typography.lineHeight, 0f)
    }

    @Test fun garbageDecodesToNull() {
        assertNull(ThemeCodec.decodeTheme("]]"))
    }

    @Test fun contrastMath() {
        assertEquals(21.0, ColorContrast.contrastRatio(0xFF000000L, 0xFFFFFFFFL), 0.01)
        assertEquals(1.0, ColorContrast.contrastRatio(0xFF777777L, 0xFF777777L), 0.0001)
    }

    @Test fun latexFileKinds() {
        assertEquals(LatexFileKind.IMAGE, LatexFileKind.of("images/fig1.JPEG"))
        assertEquals(LatexFileKind.BIB, LatexFileKind.of("refs.bib"))
        assertEquals(LatexFileKind.OTHER, LatexFileKind.of("Makefile"))
    }
}
