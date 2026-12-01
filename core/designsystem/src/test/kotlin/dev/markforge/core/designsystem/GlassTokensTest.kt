package dev.markforge.core.designsystem

import dev.markforge.core.designsystem.theme.GlassTokens
import dev.markforge.core.model.GlassStyleConfig
import dev.markforge.core.model.UiStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassTokensTest {
    private val glass = GlassStyleConfig()

    @Test fun realBlurOnlyOnApi31PlusInGlassMode() {
        assertTrue(GlassTokens.resolve(glass, false, 31).useRealBlur)
        assertFalse(GlassTokens.resolve(glass, false, 30).useRealBlur)
        assertFalse(GlassTokens.resolve(glass.copy(uiStyle = UiStyle.MATERIAL_YOU), false, 35).useRealBlur)
        assertFalse(GlassTokens.resolve(glass.copy(blurRadiusDp = 0f), false, 35).useRealBlur)
    }

    @Test fun fallbackIsDenserThanRealGlassForReadability() {
        val real = GlassTokens.resolve(glass.copy(frost = 0f), false, 34)
        val fallback = GlassTokens.resolve(glass.copy(frost = 0f), false, 26)
        assertTrue(fallback.fillAlpha >= GlassTokens.FALLBACK_MIN_FILL_LIGHT)
        assertTrue(fallback.fillAlpha > real.fillAlpha)
        assertEquals(0f, fallback.blurRadiusDp, 0f)
    }

    @Test fun clampsHostileInput() {
        val t = GlassTokens.resolve(GlassStyleConfig(blurRadiusDp = 10_000f, frost = 7f, specularSheen = -2f), true, 35)
        assertEquals(60f, t.blurRadiusDp, 0f)
        assertTrue(t.fillAlpha in 0f..1f)
        assertTrue(t.rimTopAlpha in 0f..1f)
    }

    @Test fun sheenSliderIsMonotonic() {
        val alphas = listOf(0f, 0.25f, 0.5f, 0.75f, 1f).map {
            GlassTokens.resolve(glass.copy(specularSheen = it), false, 34).rimTopAlpha
        }
        assertEquals(alphas.sorted(), alphas)
        assertTrue(alphas.last() > alphas.first())
    }

    @Test fun frostSliderIsMonotonic() {
        val alphas = listOf(0f, 0.5f, 1f).map { GlassTokens.resolve(glass.copy(frost = it), true, 34).fillAlpha }
        assertEquals(alphas.sorted(), alphas)
    }

    @Test fun nonGlassStylesHaveNoRimOrTint() {
        val flat = GlassTokens.resolve(glass.copy(uiStyle = UiStyle.MINIMAL_FLAT), false, 34)
        assertEquals(0f, flat.rimTopAlpha, 0f)
        assertEquals(0f, flat.tintMix, 0f)
        assertEquals(1f, flat.fillAlpha, 0f)
    }

    @Test fun lensOnlyOnAndroid13PlusWithABackdrop() {
        assertTrue(GlassTokens.resolve(glass, false, 33).useLens)
        assertFalse(GlassTokens.resolve(glass, false, 32).useLens)
        assertFalse(GlassTokens.resolve(glass, false, 34, hasBackdrop = false).useLens)
        assertFalse(GlassTokens.resolve(glass.copy(refraction = 0f), false, 34).useLens)
        assertFalse(GlassTokens.resolve(glass.copy(uiStyle = UiStyle.MATERIAL_YOU), false, 34).useLens)
    }

    @Test fun noBackdropMeansFrostedFallback() {
        val t = GlassTokens.resolve(glass, true, 34, hasBackdrop = false)
        assertFalse(t.useRealBlur)
        assertTrue(t.fillAlpha >= GlassTokens.FALLBACK_MIN_FILL_DARK)
    }

    @Test fun refractionSliderIsMonotonicAndVibrancyBoosts() {
        val r = listOf(0.1f, 0.5f, 1f).map { GlassTokens.resolve(glass.copy(refraction = it), false, 34).refractionDp }
        assertEquals(r.sorted(), r)
        assertTrue(GlassTokens.resolve(glass, false, 34).saturation > 1f)
    }

    @Test fun defaultGlassIsMostlyClearLikeIos() {
        // iOS 26 "regular" glass lets most of the backdrop through.
        assertTrue(GlassTokens.resolve(glass, false, 34).fillAlpha < 0.35f)
    }
}
