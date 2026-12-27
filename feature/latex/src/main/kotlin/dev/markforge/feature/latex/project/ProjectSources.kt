package dev.markforge.feature.latex.project

import java.io.File

/** What the package downloader needs to know about a project before it is compiled. */
object ProjectSources {
    private val SOURCE_EXTENSIONS = setOf("tex", "ltx", "sty", "cls", "clo", "def", "cfg")
    private const val MAX_SOURCE_BYTES = 4_000_000L

    private const val PACKAGES_FILE = ".markforge-packages"

    /**
     * Downloaded packages the last compile used. Some only show up while compiling (fonts), so
     * remembering them saves the rounds that found them.
     */
    fun knownPackages(dir: File): Set<String> = runCatching { File(dir, PACKAGES_FILE).readLines().filterTo(LinkedHashSet()) { it.isNotBlank() } }.getOrDefault(emptySet())

    fun rememberPackages(dir: File, packages: Set<String>) {
        runCatching { File(dir, PACKAGES_FILE).writeText(packages.joinToString("\n")) }
    }

    private fun files(dir: File) = dir.walkTopDown().onEnter { it == dir || !it.name.startsWith(".") }.filter { it.isFile && !it.name.startsWith(".") }

    /** The text of every LaTeX source file (read as Latin-1: only the ASCII commands matter). */
    fun texts(dir: File): Sequence<String> =
        files(dir).filter { it.extension.lowercase() in SOURCE_EXTENSIONS && it.length() <= MAX_SOURCE_BYTES }
            .mapNotNull { runCatching { it.readText(Charsets.ISO_8859_1) }.getOrNull() }

    /** The names of all the project's files: these are never looked up in TeX Live. */
    fun names(dir: File): Set<String> = files(dir).mapTo(HashSet()) { it.name }
}
