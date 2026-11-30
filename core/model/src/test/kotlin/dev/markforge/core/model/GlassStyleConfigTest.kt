package dev.markforge.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassStyleConfigTest {
    @Test fun defaultsAreAlreadyInRange() {
        assertEquals(GlassStyleConfig.Default, GlassStyleConfig.Default.clamped())
    }

    @Test fun clampsOutOfRangeAndNonFiniteValues() {
        val c = GlassStyleConfig(
            blurRadiusDp = 500f, frost = -1f, sheen = Float.NaN,
            tint = 0x00123456, tintStrength = 9f,
        ).clamped()
        assertEquals(GlassStyleConfig.MAX_BLUR, c.blurRadiusDp, 0f)
        assertEquals(0f, c.frost, 0f)
        assertEquals(0.7f, c.sheen, 0f)
        assertEquals(0xFF123456, c.tint)
        assertEquals(0.6f, c.tintStrength, 0f)
    }

    @Test fun onlyLiquidGlassBlurs() {
        assertTrue(GlassStyleConfig().usesBlur)
        assertFalse(GlassStyleConfig(blurRadiusDp = 0f).usesBlur)
        assertFalse(GlassStyleConfig(uiStyle = UiStyle.MATERIAL_YOU).usesBlur)
        assertFalse(GlassStyleConfig(uiStyle = UiStyle.MINIMAL_FLAT).usesBlur)
    }
}
