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
    val tintArgb: Long = DEFAULT_TINT,
    val backdrop: BackdropMode = BackdropMode.ANIMATED_MESH,
    val darkMode: DarkModePreference = DarkModePreference.SYSTEM,
) {
    fun clamped(): GlassStyleConfig = copy(
        blurRadiusDp = blurRadiusDp.clampOr(BLUR_RANGE, DEFAULT_BLUR),
        frost = frost.clampOr(UNIT_RANGE, DEFAULT_FROST),
        specularSheen = specularSheen.clampOr(UNIT_RANGE, DEFAULT_SHEEN),
        tintArgb = (tintArgb and 0x00FFFFFFL) or 0xFF000000L,
    )

    companion object {
        val BLUR_RANGE = 0f..60f
        val UNIT_RANGE = 0f..1f
        const val DEFAULT_BLUR = 28f
        const val DEFAULT_FROST = 0.42f
        const val DEFAULT_SHEEN = 0.65f
        const val DEFAULT_TINT = 0xFF7C8CFFL

        /** Tints offered as one-tap swatches in the customizer. */
        val TINT_SWATCHES: List<Long> = listOf(
            0xFF7C8CFFL, // periwinkle
            0xFF4FD1C5L, // glacier teal
            0xFFFF9F43L, // forge ember
            0xFFFF6B9AL, // rose quartz
            0xFFA0E86FL, // lime glass
            0xFFB8B8C8L, // smoke
        )

        private fun Float.clampOr(range: ClosedFloatingPointRange<Float>, fallback: Float): Float =
            if (isNaN() || isInfinite()) fallback else coerceIn(range)
    }
}
