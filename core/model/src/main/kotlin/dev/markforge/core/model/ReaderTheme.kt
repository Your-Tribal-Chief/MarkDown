package dev.markforge.core.model

import kotlinx.serialization.Serializable

enum class ReaderFont { SYSTEM_SANS, SERIF, EDITORIAL, JETBRAINS_MONO, NOTO_SANS_BENGALI }

enum class CodeTheme { GITHUB_LIGHT, GITHUB_DARK, NORD, DRACULA, SOLARIZED_LIGHT }

/** Colors are stored as 0xAARRGGBB longs so the model stays free of Android types. */
@Serializable
data class ReaderColors(
    val background: Long,
    val text: Long,
    val accent: Long,
    val heading: Long,
    val codeBackground: Long,
)

@Serializable
data class ReaderTypography(
    val font: ReaderFont = ReaderFont.SYSTEM_SANS,
    val fontSizeSp: Float = 17f,
    val lineHeight: Float = 1.6f,
    val paragraphSpacingEm: Float = 0.9f,
    val maxWidthDp: Float = 720f,
    val horizontalMarginDp: Float = 20f,
) {
    fun clamped(): ReaderTypography = copy(
        fontSizeSp = fontSizeSp.safe(17f).coerceIn(FONT_SIZE_RANGE),
        lineHeight = lineHeight.safe(1.6f).coerceIn(LINE_HEIGHT_RANGE),
        paragraphSpacingEm = paragraphSpacingEm.safe(0.9f).coerceIn(PARAGRAPH_RANGE),
        maxWidthDp = maxWidthDp.safe(720f).coerceIn(MAX_WIDTH_RANGE),
        horizontalMarginDp = horizontalMarginDp.safe(20f).coerceIn(MARGIN_RANGE),
    )

    companion object {
        val FONT_SIZE_RANGE = 12f..28f
        val LINE_HEIGHT_RANGE = 1.2f..2.2f
        val PARAGRAPH_RANGE = 0.2f..2.0f
        val MAX_WIDTH_RANGE = 360f..1200f
        val MARGIN_RANGE = 4f..64f
        private fun Float.safe(fallback: Float) = if (isNaN() || isInfinite()) fallback else this
    }
}

@Serializable
data class ReaderTheme(
    val id: String,
    val name: String,
    val colors: ReaderColors,
    val typography: ReaderTypography = ReaderTypography(),
    val codeTheme: CodeTheme = CodeTheme.GITHUB_LIGHT,
    val isDark: Boolean = false,
    val builtIn: Boolean = false,
)
