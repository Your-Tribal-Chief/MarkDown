package dev.markforge.core.model

object ReaderThemePresets {
    val GlassLight = ReaderTheme(
        id = "ios_glass_light", name = "Liquid Glass Light", builtIn = true,
        colors = ReaderColors(0xFFF5F7FBL, 0xFF1C1C1EL, 0xFF0060CCL, 0xFF0B0B0FL, 0xFFE9EDF5L),
        codeTheme = CodeTheme.GITHUB_LIGHT,
    )
    val GlassDark = ReaderTheme(
        id = "ios_glass_dark", name = "Liquid Glass Dark", builtIn = true, isDark = true,
        colors = ReaderColors(0xFF0F1115L, 0xFFE9EAF0L, 0xFF64B5FFL, 0xFFFFFFFFL, 0xFF1B1E26L),
        codeTheme = CodeTheme.GITHUB_DARK,
    )
    val WarmPaper = ReaderTheme(
        id = "warm_paper", name = "Warm Paper", builtIn = true,
        colors = ReaderColors(0xFFF4ECD8L, 0xFF3B2F25L, 0xFF8A4B14L, 0xFF2A1F17L, 0xFFEADFC4L),
        typography = ReaderTypography(font = ReaderFont.SERIF, lineHeight = 1.7f),
        codeTheme = CodeTheme.SOLARIZED_LIGHT,
    )
    val AmoledMidnight = ReaderTheme(
        id = "amoled_midnight", name = "AMOLED Midnight", builtIn = true, isDark = true,
        colors = ReaderColors(0xFF000000L, 0xFFD6D6D6L, 0xFF7AA2F7L, 0xFFFFFFFFL, 0xFF111318L),
        codeTheme = CodeTheme.GITHUB_DARK,
    )
    val Nord = ReaderTheme(
        id = "nord", name = "Nord", builtIn = true, isDark = true,
        colors = ReaderColors(0xFF2E3440L, 0xFFD8DEE9L, 0xFF88C0D0L, 0xFFECEFF4L, 0xFF3B4252L),
        codeTheme = CodeTheme.NORD,
    )
    val AcademicSerif = ReaderTheme(
        id = "academic_serif", name = "Academic Serif", builtIn = true,
        colors = ReaderColors(0xFFFFFFFCL, 0xFF1A1A1AL, 0xFF7A1F1FL, 0xFF000000L, 0xFFF3F1EAL),
        typography = ReaderTypography(font = ReaderFont.SERIF, fontSizeSp = 18f, lineHeight = 1.75f, maxWidthDp = 680f),
        codeTheme = CodeTheme.GITHUB_LIGHT,
    )
    val GitHubClean = ReaderTheme(
        id = "github_clean", name = "GitHub Clean", builtIn = true,
        colors = ReaderColors(0xFFFFFFFFL, 0xFF1F2328L, 0xFF0969DAL, 0xFF1F2328L, 0xFFF6F8FAL),
        codeTheme = CodeTheme.GITHUB_LIGHT,
    )
    val Dracula = ReaderTheme(
        id = "dracula", name = "Dracula", builtIn = true, isDark = true,
        colors = ReaderColors(0xFF282A36L, 0xFFF8F8F2L, 0xFFBD93F9L, 0xFFFF79C6L, 0xFF21222CL),
        codeTheme = CodeTheme.DRACULA,
    )

    val all: List<ReaderTheme> =
        listOf(GlassLight, GlassDark, WarmPaper, AmoledMidnight, Nord, AcademicSerif, GitHubClean, Dracula)

    fun byId(id: String?): ReaderTheme? = all.firstOrNull { it.id == id }
}
