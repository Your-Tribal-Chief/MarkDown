package dev.markforge.core.designsystem

import dev.markforge.core.designsystem.glass.GlassMath
import dev.markforge.core.model.GlassStyleConfig
import dev.markforge.core.model.UiStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassMathTest {
    private val cfg = GlassStyleConfig.Default

    @Test fun moreFrostMeansMoreOpaqueGlass() {
        val thin = GlassMath.paint(cfg.copy(frost = 0f), dark = false, blurAvailable = true)
        val thick = GlassMath.paint(cfg.copy(frost = 1f), dark = false, blurAvailable = true)
        assertTrue(thick.fillAlpha > thin.fillAlpha)
    }

    @Test fun withoutBlurTheFallbackIsMoreOpaqueForLegibility() {
        val blurred = GlassMath.paint(cfg, dark = false, blurAvailable = true)
        val fallback = GlassMath.paint(cfg, dark = false, blurAvailable = false)
        assertTrue(fallback.fillAlpha > blurred.fillAlpha)
        assertEquals(0f, fallback.blurDp, 0f)
        assertEquals(cfg.blurRadiusDp, blurred.blurDp, 0f)
    }

    @Test fun sheenZeroRemovesRimAndGlow() {
        val p = GlassMath.paint(cfg.copy(sheen = 0f), dark = true, blurAvailable = true)
        assertEquals(0f, p.rimAlpha, 0f)
        assertEquals(0f, p.innerGlowAlpha, 0f)
    }

    @Test fun alphasStayInRangeForExtremeInput() {
        val wild = GlassStyleConfig(frost = 50f, sheen = 50f, tintStrength = 50f, blurRadiusDp = -3f)
        listOf(true, false).forEach { dark ->
            listOf(true, false).forEach { blur ->
                val p = GlassMath.paint(wild, dark, blur)
                listOf(p.fillAlpha, p.tintAlpha, p.rimAlpha, p.innerGlowAlpha).forEach {
                    assertTrue("alpha $it out of range", it in 0f..1f)
                }
                assertTrue(p.blurDp >= 0f)
            }
        }
    }

    @Test fun nonGlassStylesAreOpaqueAndNeverBlur() {
        listOf(UiStyle.MATERIAL_YOU, UiStyle.MINIMAL_FLAT).forEach { style ->
            val p = GlassMath.paint(cfg.copy(uiStyle = style), dark = false, blurAvailable = true)
            assertTrue(p.opaque)
            assertEquals(0f, p.blurDp, 0f)
        }
        assertFalse(GlassMath.paint(cfg, dark = false, blurAvailable = true).opaque)
    }

    @Test fun pressScalesShrinkButNotTooMuch() {
        UiStyle.entries.forEach { assertTrue(GlassMath.pressScale(it) in 0.9f..0.99f) }
    }
}
