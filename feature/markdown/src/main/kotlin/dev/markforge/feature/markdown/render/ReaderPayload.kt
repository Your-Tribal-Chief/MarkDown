package dev.markforge.feature.markdown.render

import dev.markforge.core.model.CodeTheme
import dev.markforge.core.model.ReaderFont
import dev.markforge.core.model.ReaderTheme
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ReaderStyle(
    val vars: Map<String, String>,
    val codeTheme: String,
    val dark: Boolean,
    val lineNumbers: Boolean,
)

@Serializable
data class RenderPayload(
    val markdown: String,
    val math: List<MathSegment>,
    val style: ReaderStyle,
    /** Treat single line breaks as breaks (pasted answers). */
    val softBreaks: Boolean = false,
)

object ReaderStyles {
    private val json = Json { encodeDefaults = true }

    fun hex(argb: Long): String = "#" + (argb and 0xFFFFFFL).toString(16).padStart(6, '0')

    /** CSS font stacks. Bangla always falls back to the bundled Noto Sans Bengali. */
    fun fontStack(font: ReaderFont): String = when (font) {
        ReaderFont.SYSTEM_SANS -> "system-ui, Roboto, \"MF Bengali\", sans-serif"
        ReaderFont.SERIF -> "\"Noto Serif\", serif, \"MF Bengali\""
        ReaderFont.EDITORIAL -> "Georgia, \"Noto Serif\", serif, \"MF Bengali\""
        ReaderFont.JETBRAINS_MONO -> "\"JetBrains Mono\", monospace, \"MF Bengali\""
        ReaderFont.NOTO_SANS_BENGALI -> "\"MF Bengali\", system-ui, sans-serif"
    }

    fun codeThemeFile(theme: CodeTheme): String = when (theme) {
        CodeTheme.GITHUB_LIGHT -> "github.min.css"
        CodeTheme.GITHUB_DARK -> "github-dark.min.css"
        CodeTheme.NORD -> "nord.min.css"
        CodeTheme.DRACULA -> "base16/dracula.min.css"
        CodeTheme.SOLARIZED_LIGHT -> "base16/solarized-light.min.css"
    }

    fun from(theme: ReaderTheme, lineNumbers: Boolean, topInsetPx: Int = 0, bottomInsetPx: Int = 0): ReaderStyle {
        val t = theme.typography.clamped()
        fun num(f: Float) = if (f == f.toInt().toFloat()) f.toInt().toString() else "%.2f".format(java.util.Locale.ROOT, f)
        return ReaderStyle(
            vars = linkedMapOf(
                "--bg" to hex(theme.colors.background),
                "--fg" to hex(theme.colors.text),
                "--accent" to hex(theme.colors.accent),
                "--heading" to hex(theme.colors.heading),
                "--code-bg" to hex(theme.colors.codeBackground),
                "--font" to fontStack(t.font),
                "--size" to num(t.fontSizeSp) + "px",
                "--lh" to num(t.lineHeight),
                "--para" to num(t.paragraphSpacingEm) + "em",
                "--maxw" to num(t.maxWidthDp) + "px",
                "--margin" to num(t.horizontalMarginDp) + "px",
                "--top-inset" to "${topInsetPx.coerceAtLeast(0)}px",
                "--bottom-inset" to "${bottomInsetPx.coerceAtLeast(0)}px",
            ),
            codeTheme = codeThemeFile(theme.codeTheme),
            dark = theme.isDark,
            lineNumbers = lineNumbers,
        )
    }

    fun payloadJson(normalized: NormalizedMarkdown, style: ReaderStyle, softBreaks: Boolean = false): String =
        json.encodeToString(RenderPayload.serializer(), RenderPayload(normalized.markdown, normalized.math, style, softBreaks))

    fun styleJson(style: ReaderStyle): String = json.encodeToString(ReaderStyle.serializer(), style)
}
