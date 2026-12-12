package dev.markforge.feature.latex.engine

import dev.markforge.core.model.CompileError
import dev.markforge.core.model.CompileResult
import dev.markforge.core.model.Severity

/**
 * The compile → find missing files → download their TeX Live packages → compile again loop.
 * Shared by the app (LatexProjectViewModel) and the CI test that runs it against the real engine.
 */
object PackageDownloads {
    /** At most this many download-and-recompile rounds per compile (acmart needs four). */
    const val MAX_ROUNDS = 12

    class Outcome(
        val result: CompileResult,
        val downloaded: List<String>,
        val problems: List<CompileError>,
        /** The document's bitmap-only fonts were replaced by Latin Modern. */
        val usedLatinModern: Boolean,
        val rounds: Int,
    )

    val XETEX_PROBLEM = CompileError(
        "This document is written for XeLaTeX or LuaLaTeX (fontspec, polyglossia, unicode-math)",
        Severity.ERROR,
        hint = "MarkForge compiles with pdfLaTeX, which can't use system fonts. For pdfLaTeX, replace fontspec/polyglossia " +
            "with \\usepackage[T1]{fontenc} and babel (e.g. \\usepackage[english]{babel}); Bangla text needs XeLaTeX and can't be compiled on the phone yet.",
    )

    /**
     * Compiles with [compile] (given the preamble to use); while it fails because of files a TeX
     * Live package provides, installs those packages and compiles again. [progress] gets short
     * status lines.
     */
    inline fun compile(packages: TexPackages, progress: (String) -> Unit, compile: (preamble: String) -> CompileResult): Outcome {
        var preamble = ""
        var result = compile(preamble)
        val tried = HashSet<String>()
        val problems = ArrayList<CompileError>()
        val fetched = ArrayList<String>()
        var rounds = 0
        while (!result.success && !result.stopped && rounds < MAX_ROUNDS) {
            if (TexPackages.needsXeOrLuaTeX(result.log)) {
                problems += XETEX_PROBLEM
                break
            }
            val missing = TexPackages.missingFiles(result.log).filter { it !in tried }
            if (missing.any { it.lowercase() in TexPackages.XETEX_ONLY }) {
                problems += XETEX_PROBLEM
                break
            }
            if (missing.isEmpty()) {
                // Nothing to download: maybe the fonts only exist as bitmaps here.
                val fallback = TexPackages.fontFallback(result.log)
                if (fallback != null && preamble.isEmpty()) {
                    preamble = fallback
                    rounds++
                    progress("Using Latin Modern for the document's fonts")
                    result = compile(preamble)
                    continue
                }
                break
            }
            tried += missing
            val toInstall = LinkedHashSet<String>()
            var offline = false
            for (file in missing) {
                progress("Looking up $file in TeX Live")
                val pkg = try {
                    packages.packageFor(file)
                } catch (e: Exception) {
                    problems += CompileError(
                        "Couldn't look up $file: ${e.message ?: "no connection"}",
                        Severity.ERROR,
                        hint = "Missing packages are downloaded from TeX Live. Connect to the internet and compile again.",
                    )
                    offline = true
                    break
                }
                when {
                    pkg == null -> problems += CompileError(
                        "$file isn't part of TeX Live",
                        Severity.ERROR,
                        hint = "Add $file to the project (Upload files), for example from the template you got it with.",
                    )
                    pkg !in packages.installed() -> toInstall += pkg
                }
            }
            if (offline || toInstall.isEmpty()) break
            var installedNow = 0
            for (pkg in toInstall) {
                progress("Downloading the $pkg package")
                try {
                    packages.install(pkg)
                    fetched += pkg
                    installedNow++
                } catch (e: Exception) {
                    problems += CompileError(
                        "Couldn't download the $pkg package: ${e.message ?: "no connection"}",
                        Severity.ERROR,
                        hint = "Connect to the internet and compile again; packages are downloaded once and then work offline.",
                    )
                }
            }
            if (installedNow == 0) break
            rounds++
            progress("Compiling again with ${fetched.joinToString()}")
            result = compile(preamble)
        }
        if (!result.success && !result.stopped && problems.none { it === XETEX_PROBLEM } && TexPackages.needsXeOrLuaTeX(result.log)) problems += XETEX_PROBLEM
        return Outcome(result, fetched, problems, preamble.isNotEmpty() && result.success, rounds)
    }
}
