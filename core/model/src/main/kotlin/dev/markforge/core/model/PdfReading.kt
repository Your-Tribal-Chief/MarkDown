package dev.markforge.core.model

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class PdfThemeMode { ORIGINAL, SEPIA, DARK, NIGHT, CUSTOM }

enum class PdfPagingMode { VERTICAL, HORIZONTAL }

@Serializable
data class PdfReadingConfig(
    val mode: PdfThemeMode = PdfThemeMode.ORIGINAL,
    /** CUSTOM mode: page white becomes this color… */
    val customBackground: Long = 0xFF1F2A24L,
    /** …and page black becomes this one. */
    val customText: Long = 0xFFE6EFE0L,
    val paging: PdfPagingMode = PdfPagingMode.VERTICAL,
)

/**
 * Android-layout color matrices (4×5, row-major, offsets in 0–255) for PDF reading themes.
 * Pure Kotlin so the exact color math is unit tested; the UI wraps them in a ColorFilter.
 */
object PdfColorMatrices {
    val PAPER = 0xFFF4ECD8L
    val INK = 0xFF3B2F25L
    val DARK_BG = 0xFF1C1D21L
    val DARK_FG = 0xFFE3E3E6L
    val NIGHT_BG = 0xFF000000L
    val NIGHT_FG = 0xFFFFD9A6L

    fun identity(): FloatArray = floatArrayOf(
        1f, 0f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f, 0f,
        0f, 0f, 1f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )

    /** Result applies [b] first, then [a]. */
    fun concat(a: FloatArray, b: FloatArray): FloatArray {
        require(a.size == 20 && b.size == 20)
        val out = FloatArray(20)
        for (r in 0 until 4) {
            for (c in 0 until 5) {
                var v = 0f
                for (k in 0 until 4) v += a[r * 5 + k] * b[k * 5 + c]
                if (c == 4) v += a[r * 5 + 4]
                out[r * 5 + c] = v
            }
        }
        return out
    }

    fun invert(): FloatArray = floatArrayOf(
        -1f, 0f, 0f, 0f, 255f,
        0f, -1f, 0f, 0f, 255f,
        0f, 0f, -1f, 0f, 255f,
        0f, 0f, 0f, 1f, 0f,
    )

    /** Same as SVG feColorMatrix type="hueRotate". Grays are unchanged (each row sums to 1). */
    fun hueRotate(degrees: Float): FloatArray {
        val rad = degrees * PI.toFloat() / 180f
        val c = cos(rad)
        val s = sin(rad)
        return floatArrayOf(
            0.213f + c * 0.787f - s * 0.213f, 0.715f - c * 0.715f - s * 0.715f, 0.072f - c * 0.072f + s * 0.928f, 0f, 0f,
            0.213f - c * 0.213f + s * 0.143f, 0.715f + c * 0.285f + s * 0.140f, 0.072f - c * 0.072f - s * 0.283f, 0f, 0f,
            0.213f - c * 0.213f - s * 0.787f, 0.715f - c * 0.715f + s * 0.715f, 0.072f + c * 0.928f + s * 0.072f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )
    }

    /** Per channel: 0 → [low], 255 → [high]. */
    fun rangeMap(low: Long, high: Long): FloatArray {
        fun ch(color: Long, shift: Int) = ((color shr shift) and 0xFF).toFloat()
        val m = identity()
        listOf(16, 8, 0).forEachIndexed { row, shift ->
            val lo = ch(low, shift)
            val hi = ch(high, shift)
            m[row * 5 + row] = (hi - lo) / 255f
            m[row * 5 + 4] = lo
        }
        return m
    }

    /** Luminance-based duotone: white → [background], black → [text]. Colors in figures become shades. */
    fun duotone(background: Long, text: Long): FloatArray {
        fun ch(color: Long, shift: Int) = ((color shr shift) and 0xFF).toFloat()
        val m = FloatArray(20)
        listOf(16, 8, 0).forEachIndexed { row, shift ->
            val fg = ch(text, shift)
            val bg = ch(background, shift)
            val k = (bg - fg) / 255f
            m[row * 5 + 0] = k * 0.2126f
            m[row * 5 + 1] = k * 0.7152f
            m[row * 5 + 2] = k * 0.0722f
            m[row * 5 + 4] = fg
        }
        m[18] = 1f
        return m
    }

    /** Warm paper: white → paper, black → dark ink, hues kept. */
    fun sepia(): FloatArray = rangeMap(INK, PAPER)

    /** Smart dark: invert brightness but rotate hue back so red stays red, then soften the extremes. */
    fun smartDark(background: Long = DARK_BG, text: Long = DARK_FG): FloatArray =
        concat(rangeMap(background, text), concat(hueRotate(180f), invert()))

    fun forConfig(config: PdfReadingConfig): FloatArray? = when (config.mode) {
        PdfThemeMode.ORIGINAL -> null
        PdfThemeMode.SEPIA -> sepia()
        PdfThemeMode.DARK -> smartDark()
        PdfThemeMode.NIGHT -> duotone(NIGHT_BG, NIGHT_FG)
        PdfThemeMode.CUSTOM -> duotone(config.customBackground, config.customText)
    }

    /** Applies a matrix to one opaque color (used by tests and to tint page placeholders). */
    fun apply(matrix: FloatArray?, argb: Long): Long {
        if (matrix == null) return argb or 0xFF000000L
        val r = ((argb shr 16) and 0xFF).toFloat()
        val g = ((argb shr 8) and 0xFF).toFloat()
        val b = (argb and 0xFF).toFloat()
        fun row(i: Int) = (matrix[i * 5] * r + matrix[i * 5 + 1] * g + matrix[i * 5 + 2] * b + matrix[i * 5 + 3] * 255f + matrix[i * 5 + 4])
            .roundToInt().coerceIn(0, 255).toLong()
        return 0xFF000000L or (row(0) shl 16) or (row(1) shl 8) or row(2)
    }
}
