package dev.markforge.core.data

import dev.markforge.core.data.theme.ThemeCodec
import dev.markforge.core.model.Backdrop
import dev.markforge.core.model.GlassStyleConfig
import dev.markforge.core.model.ReaderThemes
import dev.markforge.core.model.UiStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ThemeCodecTest {
    @Test fun glassRoundTrip() {
        val c = GlassStyleConfig(uiStyle = UiStyle.MINIMAL_FLAT, blurRadiusDp = 12f, backdrop = Backdrop.SOLID)
        assertEquals(c, ThemeCodec.decodeGlass(ThemeCodec.encodeGlass(c)))
    }

    @Test fun corruptOrMissingGlassFallsBackToDefaults() {
        assertEquals(GlassStyleConfig.Default, ThemeCodec.decodeGlass(null))
        assertEquals(GlassStyleConfig.Default, ThemeCodec.decodeGlass("{not json"))
    }

    @Test fun unknownKeysAndBadEnumsAreTolerated() {
        val raw = """{"uiStyle":"HOLOGRAM","blurRadiusDp":999,"futureField":true}"""
        val c = ThemeCodec.decodeGlass(raw)
        assertEquals(UiStyle.LIQUID_GLASS, c.uiStyle)
        assertEquals(GlassStyleConfig.MAX_BLUR, c.blurRadiusDp, 0f)
    }

    @Test fun readerThemeRoundTripClamps() {
        val t = ReaderThemes.Dracula.copy(id = "x", fontSizeSp = 40f)
        val back = ThemeCodec.decodeTheme(ThemeCodec.encodeTheme(t))!!
        assertEquals(28f, back.fontSizeSp, 0f)
        assertNull(ThemeCodec.decodeTheme("garbage"))
    }
}
