package dev.markforge.core.designsystem.glass

import dev.markforge.core.model.GlassStyleConfig
import dev.markforge.core.model.UiStyle

/**
 * Turns user glass settings into concrete paint values. Kept free of Compose
 * types so the mapping is unit-testable on the JVM.
 */
object GlassMath {
    data class GlassPaint(
        /** Alpha of the frosted base fill laid over the blurred backdrop. */
        val fillAlpha: Float,
        /** Alpha of the user tint layered on top of the fill. */
        val tintAlpha: Float,
        /** Peak alpha of the top-left specular rim. */
        val rimAlpha: Float,
        /** Alpha of the soft inner glow along the top edge. */
        val innerGlowAlpha: Float,
        /** Blur radius in dp; zero means no live blur. */
        val blurDp: Float,
        /** Whether the surface should be fully opaque (non-glass styles). */
        val opaque: Boolean,
    )

    /**
     * @param blurAvailable false on API < 31, where we can't blur the backdrop
     *   and instead raise fill opacity so text stays legible.
     */
    fun paint(config: GlassStyleConfig, dark: Boolean, blurAvailable: Boolean): GlassPaint {
        val c = config.clamped()
        return when (c.uiStyle) {
            UiStyle.LIQUID_GLASS -> {
                val base = if (dark) 0.22f + 0.5f * c.frost else 0.28f + 0.55f * c.frost
                val fallbackBoost = if (blurAvailable && c.blurRadiusDp > 0f) 0f else 0.18f
                GlassPaint(
                    fillAlpha = (base + fallbackBoost).coerceIn(0f, 0.95f),
                    tintAlpha = c.tintStrength,
                    rimAlpha = (if (dark) 0.35f else 0.85f) * c.sheen,
                    innerGlowAlpha = (if (dark) 0.10f else 0.35f) * c.sheen,
                    blurDp = if (blurAvailable) c.blurRadiusDp else 0f,
                    opaque = false,
                )
            }
            UiStyle.MATERIAL_YOU -> GlassPaint(1f, 0f, 0f, 0f, 0f, opaque = true)
            UiStyle.MINIMAL_FLAT -> GlassPaint(1f, 0f, if (dark) 0.12f else 0.10f, 0f, 0f, opaque = true)
        }
    }

    /** Spring stiffness for press feedback; flat style feels firmer. */
    fun pressScale(style: UiStyle): Float = when (style) {
        UiStyle.LIQUID_GLASS -> 0.94f
        UiStyle.MATERIAL_YOU -> 0.97f
        UiStyle.MINIMAL_FLAT -> 0.98f
    }
}
