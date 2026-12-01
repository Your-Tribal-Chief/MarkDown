package dev.markforge.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class GlassStyleConfigTest {
    @Test fun defaultsAreAlreadyInRange() {
        val d = GlassStyleConfig()
        assertEquals(d, d.clamped())
        assertEquals(UiStyle.LIQUID_GLASS, d.uiStyle)
    }

    @Test fun outOfRangeValuesAreClamped() {
        val c = GlassStyleConfig(blurRadiusDp = 500f, frost = -3f, specularSheen = 9f, refraction = 4f).clamped()
        assertEquals(1f, c.refraction, 0f)
        assertEquals(60f, c.blurRadiusDp, 0f)
        assertEquals(0f, c.frost, 0f)
        assertEquals(1f, c.specularSheen, 0f)
    }

    @Test fun nanFallsBackToDefaults() {
        val c = GlassStyleConfig(blurRadiusDp = Float.NaN, frost = Float.POSITIVE_INFINITY).clamped()
        assertEquals(GlassStyleConfig.DEFAULT_BLUR, c.blurRadiusDp, 0f)
        assertEquals(GlassStyleConfig.DEFAULT_FROST, c.frost, 0f)
    }

    @Test fun tintAlwaysOpaque() {
        val c = GlassStyleConfig(tintArgb = 0x1234ABCDL).clamped()
        assertEquals(0xFF34ABCDL, c.tintArgb)
    }

    @Test fun codecRoundTripAndCorruptFallback() {
        val cfg = GlassStyleConfig(uiStyle = UiStyle.MINIMAL_FLAT, blurRadiusDp = 12f, backdrop = BackdropMode.PLAIN)
        assertEquals(cfg, ThemeCodec.decodeGlass(ThemeCodec.encodeGlass(cfg)))
        assertEquals(GlassStyleConfig(), ThemeCodec.decodeGlass("{not json"))
        assertEquals(GlassStyleConfig(), ThemeCodec.decodeGlass(null))
        // Unknown enum value from a future version is coerced to the default instead of crashing.
        assertEquals(UiStyle.LIQUID_GLASS, ThemeCodec.decodeGlass("""{"uiStyle":"HOLOGRAM"}""").uiStyle)
    }
}
