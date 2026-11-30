package dev.markforge.core.model

/** Rules for names the user types for files, folders, and LaTeX projects. */
object FileNames {
    private val illegal = Regex("""[\\/:*?"<>|\u0000-\u001F]""")
    private val reserved = setOf(
        "con", "prn", "aux", "nul",
        "com1", "com2", "com3", "com4", "com5", "com6", "com7", "com8", "com9",
        "lpt1", "lpt2", "lpt3", "lpt4", "lpt5", "lpt6", "lpt7", "lpt8", "lpt9",
    )
    const val MAX_LENGTH = 120

    /**
     * Turns user input into a safe single path segment. Keeps Unicode letters
     * (Bangla and other scripts) intact; strips separators, control characters,
     * leading dots, and path traversal.
     */
    fun sanitize(input: String, fallback: String = "untitled"): String {
        var s = input.trim()
            .replace(illegal, "_")
            .replace(Regex("""\s+"""), " ")
            .trim('.', ' ')
        if (s.length > MAX_LENGTH) s = s.take(MAX_LENGTH).trimEnd('.', ' ')
        if (s.isEmpty() || s.lowercase().substringBefore('.') in reserved) return fallback
        return s
    }

    /** Ensures [name] ends with [extension] (given without the dot). */
    fun withExtension(name: String, extension: String): String {
        val ext = extension.trimStart('.')
        val clean = sanitize(name)
        return if (clean.lowercase().endsWith(".${ext.lowercase()}")) clean else "$clean.$ext"
    }

    /**
     * Validates a relative path inside a project (e.g. `sections/intro.tex`).
     * Returns the normalised path, or null when it would escape the project.
     */
    fun safeRelativePath(path: String): String? {
        val parts = path.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.isEmpty() || parts.any { it == ".." }) return null
        val cleaned = parts.map { sanitize(it, fallback = "") }
        if (cleaned.any { it.isEmpty() }) return null
        return cleaned.joinToString("/")
    }
}
