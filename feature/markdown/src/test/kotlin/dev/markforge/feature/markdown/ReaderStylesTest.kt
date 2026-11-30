package dev.markforge.feature.markdown

import dev.markforge.core.model.CodeTheme
import dev.markforge.core.model.ReaderFont
import dev.markforge.core.model.ReaderThemePresets
import dev.markforge.core.model.ReaderTypography
import dev.markforge.feature.markdown.render.MathNormalizer
import dev.markforge.feature.markdown.render.ReaderStyles
import dev.markforge.feature.markdown.render.RenderPayload
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderStylesTest {
    @Test fun hexIgnoresAlpha() {
        assertEquals("#0969da", ReaderStyles.hex(0xFF0969DAL))
        assertEquals("#000000", ReaderStyles.hex(0xFF000000L))
    }

    @Test fun themeBecomesCssVariables() {
        val theme = ReaderThemePresets.Dracula.copy(typography = ReaderTypography(font = ReaderFont.SERIF, fontSizeSp = 40f, lineHeight = 1.5f))
        val s = ReaderStyles.from(theme, lineNumbers = true, topInsetPx = 96)
        assertEquals("#282a36", s.vars["--bg"])
        assertEquals("28px", s.vars["--size"])
        assertEquals("1.50", s.vars["--lh"])
        assertEquals("96px", s.vars["--top-inset"])
        assertTrue(s.vars["--font"]!!.contains("Noto Serif"))
        assertEquals("base16/dracula.min.css", s.codeTheme)
        assertTrue(s.dark && s.lineNumbers)
    }

    @Test fun everyFontStackFallsBackToBangla() {
        ReaderFont.entries.forEach { assertTrue(it.name, ReaderStyles.fontStack(it).contains("MF Bengali")) }
    }

    @Test fun everyCodeThemeMapsToABundledFile() {
        CodeTheme.entries.forEach { assertTrue(ReaderStyles.codeThemeFile(it).endsWith(".min.css")) }
    }

    @Test fun payloadRoundTripsUnicodeQuotesAndScriptTags() {
        val text = "# বাংলা \"quotes\" </script> \$x\$\n\u2028line"
        val json = ReaderStyles.payloadJson(MathNormalizer.normalize(text), ReaderStyles.from(ReaderThemePresets.GlassLight, false))
        val back = Json.decodeFromString(RenderPayload.serializer(), json)
        assertEquals("x", back.math.single().tex)
        assertTrue(back.markdown.startsWith("# বাংলা \"quotes\" </script> "))
        assertTrue(json.contains("\"t\":\"x\"") && json.contains("\"d\":false"))
    }
}
