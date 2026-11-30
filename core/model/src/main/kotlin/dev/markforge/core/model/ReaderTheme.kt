package dev.markforge.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class ReaderFont { SYSTEM_SANS, SERIF, EDITORIAL, JETBRAINS_MONO, NOTO_SANS_BENGALI }

@Serializable
enum class CodeTheme { GITHUB_LIGHT, GITHUB_DARK, NORD, DRACULA, SOLARIZED_LIGHT }

/**
 * A Markdown reading theme. Colors are ARGB packed into Long so the model
 * stays free of Android types and serializes cleanly.
 */
@Serializable
data class ReaderTheme(
    val id: String,
    val name: String,
    val isBuiltIn: Boolean,
    val isDark: Boolean,
    val background: Long,
    val text: Long,
    val accent: Long,
    val heading: Long,
    val codeTheme: CodeTheme,
    val font: ReaderFont = ReaderFont.SYSTEM_SANS,
    val fontSizeSp: Float = 17f,
    val lineHeight: Float = 1.6f,
    val paragraphSpacingEm: Float = 0.9f,
    val maxWidthDp: Int = 720,
    val horizontalMarginDp: Int = 20,
) {
    /** Returns a copy with every numeric setting forced into its allowed range. */
    fun clamped(): ReaderTheme = copy(
        fontSizeSp = fontSizeSp.coerceIn(MIN_FONT_SP, MAX_FONT_SP),
        lineHeight = lineHeight.coerceIn(MIN_LINE_HEIGHT, MAX_LINE_HEIGHT),
        paragraphSpacingEm = paragraphSpacingEm.coerceIn(0f, 3f),
        maxWidthDp = maxWidthDp.coerceIn(320, 1400),
        horizontalMarginDp = horizontalMarginDp.coerceIn(0, 64),
    )

    companion object {
        const val MIN_FONT_SP = 12f
        const val MAX_FONT_SP = 28f
        const val MIN_LINE_HEIGHT = 1.2f
        const val MAX_LINE_HEIGHT = 2.2f
    }
}
