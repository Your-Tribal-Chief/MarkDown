package dev.markforge.core.model

import kotlinx.serialization.Serializable

enum class UiStyle { LIQUID_GLASS, MATERIAL_YOU, MINIMAL_FLAT }

enum class BackdropMode { ANIMATED_MESH, STATIC_MESH, PLAIN }

enum class DarkModePreference { SYSTEM, LIGHT, DARK }

/**
 * Everything the Liquid Glass customizer controls. Values coming from storage or sliders
 * always pass through [clamped] so a corrupt preference can never produce a broken UI.
 */
@Serializable
data class GlassStyleConfig(
    val uiStyle: UiStyle = UiStyle.LIQUID_GLASS,
    val blurRadiusDp: Float = DEFAULT_BLUR,
    val frost: Float = DEFAULT_FROST,
    val specularSheen: Float = DEFAULT_SHEEN,
    /** How strongly glass edges bend what's behind them (lens effect, Android 13+). */
    val refraction: Float = DEFAULT_REFRACTION,
    val tintArgb: Long = DEFAULT_TINT,
    val backdrop: BackdropMode = BackdropMode.ANIMATED_MESH,
    val darkMode: DarkModePreference = DarkModePreference.SYSTEM,
) {
    fun clamped(): GlassStyleConfig = copy(
        blurRadiusDp = blurRadiusDp.clampOr(BLUR_RANGE, DEFAULT_BLUR),
        frost = frost.clampOr(UNIT_RANGE, DEFAULT_FROST),
        specularSheen = specularSheen.clampOr(UNIT_RANGE, DEFAULT_SHEEN),
        refraction = refraction.clampOr(UNIT_RANGE, DEFAULT_REFRACTION),
        tintArgb = (tintArgb and 0x00FFFFFFL) or 0xFF000000L,
    )

    companion object {
        val BLUR_RANGE = 0f..60f
        val UNIT_RANGE = 0f..1f
        // Tuned to iOS 26 "regular" Liquid Glass: modest blur, light frost, bright rim, visible lensing.
        const val DEFAULT_BLUR = 18f
        const val DEFAULT_FROST = 0.28f
        const val DEFAULT_SHEEN = 0.75f
        const val DEFAULT_REFRACTION = 0.6f
        /** iOS system blue. */
        const val DEFAULT_TINT = 0xFF0A84FFL

        /** Tints offered as one-tap swatches in the customizer. */
        val TINT_SWATCHES: List<Long> = listOf(
            0xFF0A84FFL, // iOS blue
            0xFF7C8CFFL, // periwinkle
            0xFF4FD1C5L, // glacier teal
            0xFFFF9F43L, // forge ember
            0xFFFF6B9AL, // rose quartz
            0xFFB8B8C8L, // smoke
        )

        private fun Float.clampOr(range: ClosedFloatingPointRange<Float>, fallback: Float): Float =
            if (isNaN() || isInfinite()) fallback else coerceIn(range)
    }
}
