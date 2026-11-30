package dev.markforge.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class UiStyle { LIQUID_GLASS, MATERIAL_YOU, MINIMAL_FLAT }

@Serializable
enum class Backdrop { MESH_ANIMATED, MESH_STATIC, SOLID }

@Serializable
enum class DarkMode { SYSTEM, LIGHT, DARK }

/** Settings for the Liquid Glass app chrome. All fractions are 0..1. */
@Serializable
data class GlassStyleConfig(
    val uiStyle: UiStyle = UiStyle.LIQUID_GLASS,
    val blurRadiusDp: Float = DEFAULT_BLUR,
    val frost: Float = 0.55f,
    val sheen: Float = 0.7f,
    val tint: Long = 0xFF5B8CFF,
    val tintStrength: Float = 0.12f,
    val backdrop: Backdrop = Backdrop.MESH_ANIMATED,
    val darkMode: DarkMode = DarkMode.SYSTEM,
) {
    fun clamped(): GlassStyleConfig = copy(
        blurRadiusDp = blurRadiusDp.safe(DEFAULT_BLUR).coerceIn(MIN_BLUR, MAX_BLUR),
        frost = frost.safe(0.55f).coerceIn(0f, 1f),
        sheen = sheen.safe(0.7f).coerceIn(0f, 1f),
        tint = 0xFF000000 or (tint and 0xFFFFFF),
        tintStrength = tintStrength.safe(0.12f).coerceIn(0f, 0.6f),
    )

    /** Glass surfaces only blur in the Liquid Glass style; other styles stay opaque. */
    val usesBlur: Boolean get() = uiStyle == UiStyle.LIQUID_GLASS && blurRadiusDp > 0f

    companion object {
        const val MIN_BLUR = 0f
        const val MAX_BLUR = 60f
        const val DEFAULT_BLUR = 24f
        val Default = GlassStyleConfig()

        private fun Float.safe(fallback: Float) = if (isNaN() || isInfinite()) fallback else this
    }
}
