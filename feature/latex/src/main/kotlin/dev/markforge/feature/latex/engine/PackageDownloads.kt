package dev.markforge.feature.latex.engine

import dev.markforge.core.model.CompileError
import dev.markforge.core.model.CompileResult
import dev.markforge.core.model.Severity

/**
 * Gets a project compiled with the TeX Live packages it needs. Shared by the app
 * (LatexProjectViewModel) and the tests that run it against the real engine and real projects.
 *
 * 1. Read the project and download every package it asks for, together ([TexPackages.installRequested]).
 * 2. Compile. What only TeX itself can find out (a font, a file a package asks for conditionally)
 *    shows up in the log: download that and compile again, for as long as that gets anywhere.
 * 3. When nothing more can be fetched, compile to the end with what there is. Like on Overleaf, a
 *    document with errors still gives its PDF.
 */
object PackageDownloads {
    /** Only against an endless loop: every round must install something new. */
    const val MAX_ROUNDS = 40

    class Outcome(
        val result: CompileResult,
        val downloaded: List<String>,
        val problems: List<CompileError>,
        /** The document's bitmap-only fonts were replaced by Latin Modern. */
        val usedLatinModern: Boolean,
        val rounds: Int,
        /** Every downloaded package the project uses: pass it back as "known" next time. */
        val packages: Set<String>,
    )

    val XETEX_PROBLEM = CompileError(
        "This document is written for XeLaTeX or LuaLaTeX (fontspec, polyglossia, unicode-math)",
        Severity.ERROR,
        hint = "MarkForge compiles with pdfLaTeX, which can't use system fonts. For pdfLaTeX, replace fontspec/polyglossia " +
            "with \\usepackage[T1]{fontenc} and babel (e.g. \\usepackage[english]{babel}); Bangla text needs XeLaTeX and can't be compiled on the phone yet.",
    )

    fun downloadProblems(errors: Map<String, Exception>): Map<String, CompileError> = errors.mapValues { (pkg, e) ->
        CompileError(
            "Couldn't download the $pkg package: ${e.message ?: "no connection"}",
            Severity.ERROR,
            hint = "Connect to the internet and compile again; packages are downloaded once and then work offline.",
        )
    }

    /**
     * [sources]: the text of the project's LaTeX files; [own]: the names of all its files.
     * [compile] runs TeX with a preamble; with stopOnMissing it may end early when a TeX Live file
     * is missing. [known]: packages an earlier compile of this project turned out to need.
     * [progress] gets short status lines.
     */
    inline fun compile(
        packages: TexPackages,
        sources: Sequence<String>,
        own: Set<String>,
        known: Set<String> = emptySet(),
        noinline progress: (String) -> Unit,
        compile: (preamble: String, stopOnMissing: Boolean) -> CompileResult,
    ): Outcome {
        var latinModern = ""
        // microtype's font expansion fails on a font without glyph files, without naming it; with
        // expansion off, the same compile says which font it is.
        var noExpansion = ""
        val problems = LinkedHashMap<String, CompileError>()
        val fetched = ArrayList<String>()
        val use = LinkedHashSet(known)

        try {
            progress("Checking which packages this project needs")
            val requested = packages.installRequested(sources, own, progress)
            fetched += requested.installed
            use += requested.needed
            problems += downloadProblems(requested.failed)
        } catch (e: java.io.IOException) {
            problems["index"] = CompileError("Couldn't look up packages: ${e.message ?: "no connection"}", Severity.ERROR, hint = "Connect to the internet and compile again.")
        }

        if (fetched.isNotEmpty()) progress("Compiling with ${fetched.size} downloaded ${if (fetched.size == 1) "package" else "packages"}")
        packages.active = use.toSet()
        var result = compile("", true)
        val tried = HashSet<String>()
        var rounds = 1
        while (!result.stopped && rounds < MAX_ROUNDS) {
            if (TexPackages.needsXeOrLuaTeX(result.log)) break
            val names = TexPackages.missingFiles(result.log).filter { it !in own }
            // "Font x at 600 not found": its package may bring the font in another form.
            val fonts = TexPackages.fontsWithoutGlyphs(result.log).flatMap { listOf("$it.pfb", "$it.vf", "$it.tfm") }
            val missing = (names + fonts).filter { tried.add(it) }
            val found = try {
                packages.packagesFor(missing)
            } catch (e: java.io.IOException) {
                problems["index"] = CompileError("Couldn't look up packages: ${e.message ?: "no connection"}", Severity.ERROR, hint = "Connect to the internet and compile again.")
                break
            }
            val have = packages.installed().toSet()
            // Not in TeX Live 2023: a package made since then is in the current TeX Live, nearly
            // always under the name of its file (keytheorems.sty -> keytheorems).
            val newer = missing.filter { it !in found && (it.endsWith(".sty") || it.endsWith(".cls")) }.map { it.substringBeforeLast('.') }
                .filter { it !in have && packages.installNewer(it) }
            fetched += newer
            // On the phone already, for another project.
            val owners = if (missing.isEmpty()) emptyMap() else packages.owners()
            val present = (missing.mapNotNull { owners[it] } + found.values.filter { it in have }).filter { it !in use }.distinct()
            use += present
            use += newer
            val toInstall = found.values.toSet().filter { it !in have && it !in problems }
            if (toInstall.isNotEmpty()) {
                progress(TexPackages.downloading(toInstall))
                val errors = packages.installAll(toInstall)
                problems += downloadProblems(errors)
                val new = toInstall.filter { it !in errors }
                fetched += new
                use += new
                if (new.isEmpty() && present.isEmpty()) break
                noExpansion = ""
                progress("Compiling again with ${new.joinToString()}")
            } else if (newer.isNotEmpty() || present.isNotEmpty()) {
                noExpansion = ""
                progress("Compiling again with ${(newer + present).joinToString()}")
            } else {
                // Nothing to download: maybe the fonts only exist as bitmaps here.
                val fallback = if (latinModern.isEmpty()) TexPackages.fontFallback(result.log) else null
                if (fallback != null) {
                    latinModern = fallback
                    progress("Using Latin Modern for the document's fonts")
                } else if (noExpansion.isEmpty() && TexPackages.expansionFailed(result.log)) {
                    noExpansion = TexPackages.NO_EXPANSION
                    progress("Looking for a font the document uses")
                } else {
                    break
                }
            }
            rounds++
            packages.active = use.toSet()
            result = compile(latinModern + noExpansion, true)
        }
        // Ended early on a file nothing can provide: let TeX go on without it.
        if (result.partial && !result.stopped) {
            progress("Finishing without the files TeX Live doesn't have")
            rounds++
            result = compile(latinModern + noExpansion, false)
        }
        if (!result.success && !result.stopped) {
            if (TexPackages.needsXeOrLuaTeX(result.log) || TexPackages.missingFiles(result.log).any { it.lowercase() in TexPackages.XETEX_ONLY }) {
                problems["xetex"] = XETEX_PROBLEM
            }
            val lost = TexPackages.missingFiles(result.log).filter { it !in packages.bundled && it.lowercase() !in TexPackages.XETEX_ONLY }
            val known = runCatching { packages.packagesFor(lost) }.getOrDefault(emptyMap())
            lost.filter { it !in known }.take(5).forEach {
                problems[it] = CompileError(
                    "$it isn't part of TeX Live",
                    Severity.ERROR,
                    hint = "Add $it to the project (Upload files), for example from the template you got it with.",
                )
            }
        }
        return Outcome(result, fetched, problems.values.toList(), latinModern.isNotEmpty() && result.success, rounds, use)
    }
}
