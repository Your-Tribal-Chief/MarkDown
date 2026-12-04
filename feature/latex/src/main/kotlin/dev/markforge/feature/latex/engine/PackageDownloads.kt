package dev.markforge.feature.latex.engine

import dev.markforge.core.model.CompileError
import dev.markforge.core.model.CompileResult
import dev.markforge.core.model.Severity

/**
 * The compile → find missing files → download their TeX Live packages → compile again loop.
 * Shared by the app (LatexProjectViewModel) and the CI test that runs it against the real engine.
 */
object PackageDownloads {
    /** At most this many download-and-recompile rounds per compile (acmart needs about five). */
    const val MAX_ROUNDS = 12

    class Outcome(val result: CompileResult, val downloaded: List<String>, val problems: List<CompileError>)

    /**
     * Compiles with [compile]; while it fails because of files a TeX Live package provides,
     * installs those packages and compiles again. [progress] gets short status lines.
     */
    inline fun compile(packages: TexPackages, progress: (String) -> Unit, compile: () -> CompileResult): Outcome {
        var result = compile()
        val tried = HashSet<String>()
        val problems = ArrayList<CompileError>()
        val fetched = ArrayList<String>()
        var rounds = 0
        while (!result.success && !result.stopped && rounds < MAX_ROUNDS) {
            val missing = TexPackages.missingFiles(result.log).filter { it !in tried }
            // Guessed packages (cm-super) only when no named file explains the failure: once the
            // named ones are installed (e.g. acmart's fonts) the guess is often not needed.
            val direct = if (missing.isNotEmpty()) emptyList() else TexPackages.missingPackages(result.log).filter { "pkg:$it" !in tried && it !in packages.installed() }
            if (missing.isEmpty() && direct.isEmpty()) break
            tried += missing
            tried += direct.map { "pkg:$it" }
            val toInstall = LinkedHashSet<String>(direct)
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
            result = compile()
        }
        return Outcome(result, fetched, problems)
    }
}
