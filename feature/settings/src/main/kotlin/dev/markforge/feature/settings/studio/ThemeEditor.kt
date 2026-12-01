package dev.markforge.feature.settings.studio

import dev.markforge.core.model.CodeTheme
import dev.markforge.core.model.ColorContrast
import dev.markforge.core.model.ReaderColors
import dev.markforge.core.model.ReaderFont
import dev.markforge.core.model.ReaderTheme
import dev.markforge.core.model.ReaderTypography

enum class ColorRole(val label: String) {
    BACKGROUND("Background"),
    TEXT("Text"),
    HEADING("Headings"),
    ACCENT("Links and accents"),
    CODE_BACKGROUND("Code background"),
}

/** Working copy of a reading theme in the Theme Studio. */
data class ThemeDraft(
    val sourceId: String?,
    val sourceIsCustom: Boolean,
    val name: String,
    val colors: ReaderColors,
    val typography: ReaderTypography,
    val codeTheme: CodeTheme,
) {
    val isDark: Boolean get() = ColorContrast.relativeLuminance(colors.background) < 0.2

    fun color(role: ColorRole): Long = when (role) {
        ColorRole.BACKGROUND -> colors.background
        ColorRole.TEXT -> colors.text
        ColorRole.HEADING -> colors.heading
        ColorRole.ACCENT -> colors.accent
        ColorRole.CODE_BACKGROUND -> colors.codeBackground
    }
}

sealed interface ThemeEdit {
    data class Load(val theme: ReaderTheme) : ThemeEdit
    data class Name(val value: String) : ThemeEdit
    data class Font(val font: ReaderFont) : ThemeEdit
    data class Size(val sp: Float) : ThemeEdit
    data class LineHeight(val value: Float) : ThemeEdit
    data class Paragraph(val em: Float) : ThemeEdit
    data class MaxWidth(val dp: Float) : ThemeEdit
    data class Margin(val dp: Float) : ThemeEdit
    data class SetColor(val role: ColorRole, val argb: Long) : ThemeEdit
    data class Code(val theme: CodeTheme) : ThemeEdit
}

sealed interface ThemeIssue {
    val message: String

    data class LowTextContrast(val ratio: Double) : ThemeIssue {
        override val message get() = "Text contrast is %.1f:1; aim for at least 4.5:1 so long reads stay comfortable.".format(java.util.Locale.ROOT, ratio)
    }
    data class LowAccentContrast(val ratio: Double) : ThemeIssue {
        override val message get() = "Links are hard to see (%.1f:1 against the background).".format(java.util.Locale.ROOT, ratio)
    }
    data class LowCodeContrast(val ratio: Double) : ThemeIssue {
        override val message get() = "Code text is hard to read on the code background (%.1f:1).".format(java.util.Locale.ROOT, ratio)
    }
    data object BlankName : ThemeIssue {
        override val message get() = "Give the theme a name."
    }
}

object ThemeEditor {
    fun draftOf(theme: ReaderTheme) = ThemeDraft(
        sourceId = theme.id,
        sourceIsCustom = !theme.builtIn,
        name = if (theme.builtIn) "${theme.name} (my version)" else theme.name,
        colors = theme.colors,
        typography = theme.typography.clamped(),
        codeTheme = theme.codeTheme,
    )

    fun reduce(d: ThemeDraft, e: ThemeEdit): ThemeDraft = when (e) {
        is ThemeEdit.Load -> draftOf(e.theme)
        is ThemeEdit.Name -> d.copy(name = e.value.take(40))
        is ThemeEdit.Font -> d.copy(typography = d.typography.copy(font = e.font))
        is ThemeEdit.Size -> d.copy(typography = d.typography.copy(fontSizeSp = e.sp).clamped())
        is ThemeEdit.LineHeight -> d.copy(typography = d.typography.copy(lineHeight = e.value).clamped())
        is ThemeEdit.Paragraph -> d.copy(typography = d.typography.copy(paragraphSpacingEm = e.em).clamped())
        is ThemeEdit.MaxWidth -> d.copy(typography = d.typography.copy(maxWidthDp = e.dp).clamped())
        is ThemeEdit.Margin -> d.copy(typography = d.typography.copy(horizontalMarginDp = e.dp).clamped())
        is ThemeEdit.Code -> d.copy(codeTheme = e.theme)
        is ThemeEdit.SetColor -> {
            val c = e.argb or 0xFF000000L
            d.copy(
                colors = when (e.role) {
                    ColorRole.BACKGROUND -> d.colors.copy(background = c)
                    ColorRole.TEXT -> d.colors.copy(text = c)
                    ColorRole.HEADING -> d.colors.copy(heading = c)
                    ColorRole.ACCENT -> d.colors.copy(accent = c)
                    ColorRole.CODE_BACKGROUND -> d.colors.copy(codeBackground = c)
                },
            )
        }
    }

    fun issues(d: ThemeDraft): List<ThemeIssue> = buildList {
        val text = ColorContrast.contrastRatio(d.colors.text, d.colors.background)
        if (text < 4.5) add(ThemeIssue.LowTextContrast(text))
        val accent = ColorContrast.contrastRatio(d.colors.accent, d.colors.background)
        if (accent < 3.0) add(ThemeIssue.LowAccentContrast(accent))
        val code = ColorContrast.contrastRatio(d.colors.text, d.colors.codeBackground)
        if (code < 4.5) add(ThemeIssue.LowCodeContrast(code))
        if (d.name.isBlank()) add(ThemeIssue.BlankName)
    }

    /** Warnings never block saving (it's the user's theme), but a missing name does. */
    fun canSave(d: ThemeDraft): Boolean = d.name.isNotBlank()

    /** [asNew] forks a new theme; otherwise a custom source is updated in place. */
    fun toTheme(d: ThemeDraft, asNew: Boolean): ReaderTheme = ReaderTheme(
        id = if (!asNew && d.sourceIsCustom && d.sourceId != null) d.sourceId else "",
        name = d.name.trim(),
        colors = d.colors,
        typography = d.typography.clamped(),
        codeTheme = d.codeTheme,
        isDark = d.isDark,
        builtIn = false,
    )
}

/** Parses #RGB, #RRGGBB or #AARRGGBB (the # is optional). Returns an opaque color or null. */
object ColorHex {
    fun parse(input: String): Long? {
        val h = input.trim().removePrefix("#")
        if (h.isEmpty() || h.any { it !in "0123456789abcdefABCDEF" }) return null
        val rgb = when (h.length) {
            3 -> h.map { "$it$it" }.joinToString("")
            6 -> h
            8 -> h.substring(2)
            else -> return null
        }
        return rgb.toLong(16) or 0xFF000000L
    }

    fun format(argb: Long): String = "#" + (argb and 0xFFFFFFL).toString(16).uppercase().padStart(6, '0')
}
