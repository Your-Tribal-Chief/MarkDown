package dev.markforge.core.model

/** The eight built-in Markdown reading presets. */
object ReaderThemes {
    val LiquidGlassLight = ReaderTheme(
        id = "glass_light", name = "Liquid Glass Light", isBuiltIn = true, isDark = false,
        background = 0xFFF5F7FB, text = 0xFF1C1F26, accent = 0xFF2F6BEB, heading = 0xFF0E1630,
        codeTheme = CodeTheme.GITHUB_LIGHT,
    )
    val LiquidGlassDark = ReaderTheme(
        id = "glass_dark", name = "Liquid Glass Dark", isBuiltIn = true, isDark = true,
        background = 0xFF10131C, text = 0xFFE3E7F0, accent = 0xFF7FA8FF, heading = 0xFFFFFFFF,
        codeTheme = CodeTheme.GITHUB_DARK,
    )
    val WarmPaper = ReaderTheme(
        id = "warm_paper", name = "Warm Paper", isBuiltIn = true, isDark = false,
        background = 0xFFF4ECD8, text = 0xFF3B2F22, accent = 0xFF8A4B14, heading = 0xFF2A1F14,
        codeTheme = CodeTheme.SOLARIZED_LIGHT, font = ReaderFont.SERIF, lineHeight = 1.75f,
    )
    val AmoledMidnight = ReaderTheme(
        id = "amoled", name = "AMOLED Midnight", isBuiltIn = true, isDark = true,
        background = 0xFF000000, text = 0xFFD6D6D6, accent = 0xFF5EB1FF, heading = 0xFFFFFFFF,
        codeTheme = CodeTheme.GITHUB_DARK,
    )
    val Nord = ReaderTheme(
        id = "nord", name = "Nord", isBuiltIn = true, isDark = true,
        background = 0xFF2E3440, text = 0xFFD8DEE9, accent = 0xFF88C0D0, heading = 0xFFECEFF4,
        codeTheme = CodeTheme.NORD,
    )
    val AcademicSerif = ReaderTheme(
        id = "academic", name = "Academic Serif", isBuiltIn = true, isDark = false,
        background = 0xFFFFFFFF, text = 0xFF222222, accent = 0xFF1A4D8F, heading = 0xFF111111,
        codeTheme = CodeTheme.GITHUB_LIGHT, font = ReaderFont.SERIF, fontSizeSp = 18f,
        lineHeight = 1.7f, maxWidthDp = 680,
    )
    val GitHubClean = ReaderTheme(
        id = "github", name = "GitHub Clean", isBuiltIn = true, isDark = false,
        background = 0xFFFFFFFF, text = 0xFF1F2328, accent = 0xFF0969DA, heading = 0xFF1F2328,
        codeTheme = CodeTheme.GITHUB_LIGHT, fontSizeSp = 16f, lineHeight = 1.5f,
    )
    val Dracula = ReaderTheme(
        id = "dracula", name = "Dracula", isBuiltIn = true, isDark = true,
        background = 0xFF282A36, text = 0xFFF8F8F2, accent = 0xFFBD93F9, heading = 0xFFFF79C6,
        codeTheme = CodeTheme.DRACULA,
    )

    val all: List<ReaderTheme> = listOf(
        LiquidGlassLight, LiquidGlassDark, WarmPaper, AmoledMidnight,
        Nord, AcademicSerif, GitHubClean, Dracula,
    )

    fun byId(id: String?): ReaderTheme? = all.firstOrNull { it.id == id }
}
