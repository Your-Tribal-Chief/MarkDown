package dev.markforge.core.designsystem.theme

import dev.markforge.core.model.GlassStyleConfig
import dev.markforge.core.model.UiStyle
import kotlin.math.max

/**
 * Resolved, render-ready numbers for one glass layer. Pure so it can be unit tested:
 * the UI only reads these values.
 */
data class GlassTokens(
    val useRealBlur: Boolean,
    val blurRadiusDp: Float,
    /** Alpha of the frosted tint fill laid over the blurred backdrop. */
    val fillAlpha: Float,
    /** Top-left specular edge alpha (the bright rim). */
    val rimTopAlpha: Float,
    /** Bottom-right counter-rim alpha (light bouncing back through the glass). */
    val rimBottomAlpha: Float,
    /** Inner luminosity: soft white glow across the top of the surface. */
    val innerGlowAlpha: Float,
    /** How strongly the user tint colors the fill (0 = neutral glass). */
    val tintMix: Float,
    /** Lens: how far content is pulled inward at the rim (0 = no lens; Android 13+ only). */
    val refractionDp: Float = 0f,
    /** Lens: red/blue separation at the rim. */
    val dispersionDp: Float = 0f,
    /** Vibrancy: >1 makes the content behind the glass more saturated, like Apple's materials. */
    val saturation: Float = 1f,
    /** Strength of the shader-drawn specular rim (0..1). */
    val lensRim: Float = 0f,
) {
    val useLens: Boolean get() = refractionDp > 0f

    companion object {
        const val MIN_BLUR_API = 31
        const val MIN_LENS_API = 33

        /** Without a real blur, glass must be more opaque or text over busy backdrops gets unreadable. */
        const val FALLBACK_MIN_FILL_LIGHT = 0.80f
        const val FALLBACK_MIN_FILL_DARK = 0.74f

        /** [hasBackdrop] is false where nothing can be captured behind the glass (e.g. over a WebView). */
        fun resolve(config: GlassStyleConfig, isDark: Boolean, sdkInt: Int, hasBackdrop: Boolean = true): GlassTokens {
            val c = config.clamped()
            val glass = c.uiStyle == UiStyle.LIQUID_GLASS
            val realBlur = glass && sdkInt >= MIN_BLUR_API && c.blurRadiusDp >= 1f && hasBackdrop
            val lens = realBlur && sdkInt >= MIN_LENS_API && c.refraction > 0.01f
            // iOS glass is mostly clear: the blur and lens do the work, the fill only adds a little frost.
            val baseFill = if (isDark) 0.16f + 0.50f * c.frost else 0.10f + 0.55f * c.frost
            val fill = when {
                !glass -> 1f
                realBlur -> baseFill
                else -> max(baseFill, if (isDark) FALLBACK_MIN_FILL_DARK else FALLBACK_MIN_FILL_LIGHT)
            }
            val rimScale = if (isDark) 0.65f else 1f
            val rimTop = if (glass) (0.18f + 0.62f * c.specularSheen) * rimScale else 0f
            return GlassTokens(
                useRealBlur = realBlur,
                blurRadiusDp = if (realBlur) c.blurRadiusDp else 0f,
                fillAlpha = fill.coerceIn(0f, 1f),
                rimTopAlpha = rimTop.coerceIn(0f, 1f),
                rimBottomAlpha = (rimTop * 0.28f).coerceIn(0f, 1f),
                innerGlowAlpha = if (glass) (0.04f + 0.16f * c.specularSheen) * rimScale else 0f,
                tintMix = if (glass) 0.02f + 0.10f * c.frost else 0f,
                refractionDp = if (lens) 4f + 16f * c.refraction else 0f,
                dispersionDp = if (lens) 0.4f + 1.6f * c.refraction else 0f,
                saturation = if (lens) 1.45f - 0.25f * c.frost else 1f,
                lensRim = if (lens) ((0.22f + 0.5f * c.specularSheen) * (if (isDark) 0.75f else 1f)).coerceIn(0f, 1f) else 0f,
            )
        }
    }
}
