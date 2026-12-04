package dev.markforge.feature.latex

import dev.markforge.core.model.CompileResult
import dev.markforge.feature.latex.engine.PackageDownloads
import dev.markforge.feature.latex.engine.TexPackages
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * End to end, in CI (MF_NET_TEST=1 and MF_TEX_SMOKE=1): an ACM paper (acmart isn't bundled) is
 * compiled by the shipped engine through the app's own engine page and worker (tools/texsmoke/
 * compile.mjs), and the app's download loop (PackageDownloads + TexPackages) fetches acmart and
 * every font and package it needs from TeX Live 2023 until it compiles.
 *
 * Writes the final log and the package list to build/texpkg-check/ (CI publishes them).
 */
class PackageDownloadCompileTest {
    @Test fun acmPaperCompilesAfterDownloadingItsPackages() {
        assumeTrue("set MF_NET_TEST=1 and MF_TEX_SMOKE=1 to run", System.getenv("MF_NET_TEST") == "1" && System.getenv("MF_TEX_SMOKE") == "1")
        val root = File(System.getProperty("markforge.root"))
        val bundle = File(System.getProperty("markforge.texbundle"))
        val out = File(root, "feature/latex/build/texpkg-check").apply { deleteRecursively(); mkdirs() }
        val packages = TexPackages(File(out, "tex_packages"))
        val project = File(out, "acm").apply { mkdirs() }
        File(project, "main.tex").writeText(
            """
            \documentclass[sigconf]{acmart}
            \begin{document}
            \title{On-device test}
            \author{Ada Lovelace}
            \affiliation{\institution{BUET}\city{Dhaka}\country{Bangladesh}}
            \begin{abstract}A short abstract.\end{abstract}
            \maketitle
            \section{Introduction}
            Text, \texttt{code} and math ${'$'}x^2 + \alpha${'$'}.
            \end{document}
            """.trimIndent(),
        )
        val report = StringBuilder()
        var round = 0
        val outcome = PackageDownloads.compile(packages, progress = { report.append("  ").append(it).append('\n') }) {
            round++
            val started = System.currentTimeMillis()
            val process = ProcessBuilder(
                "node", File(root, "tools/texsmoke/compile.mjs").absolutePath, bundle.absolutePath,
                File(root, "feature/latex/src/main/assets/tex").absolutePath, project.absolutePath, "main.tex", packages.treeDir.absolutePath,
            ).directory(File(root, "tools/texsmoke")).redirectError(File(out, "compile-$round.stderr.txt")).start()
            val json = process.inputStream.bufferedReader().readText()
            check(process.waitFor(20, TimeUnit.MINUTES)) { "compile timed out" }
            val log = jsonString(json, "fullLog")
            File(out, "compile-$round.log").writeText(log.ifEmpty { json })
            val exit = Regex("\"exitCode\":(-?\\d+)").find(json)?.groupValues?.get(1)?.toInt() ?: -1
            report.append("round $round: exit $exit, ${(System.currentTimeMillis() - started) / 1000} s, installed ${packages.installed()}\n")
            CompileResult(success = exit == 0 && File(project, "main.pdf").isFile, pdfPath = null, log = log.ifEmpty { json }, diagnostics = emptyList(), passes = 0, durationMs = 0)
        }
        report.append("downloaded: ${outcome.downloaded}\nproblems: ${outcome.problems.map { it.message }}\n")
        report.append("missing in final log: ${TexPackages.missingFiles(outcome.result.log)}\n")
        File(out, "report.txt").writeText(report.toString())
        println(report)
        assertTrue("acmart wasn't downloaded:\n$report", "acmart" in packages.installed())
        assertTrue("the ACM paper didn't compile:\n$report\n" + outcome.result.log.takeLast(6000), outcome.result.success)
    }

    /** The string value of [key] in a flat JSON object (no regex: the log is megabytes long). */
    private fun jsonString(json: String, key: String): String {
        val start = json.indexOf("\"$key\":\"").takeIf { it >= 0 } ?: return ""
        val sb = StringBuilder()
        var i = start + key.length + 4
        while (i < json.length) {
            val c = json[i]
            when {
                c == '"' -> return sb.toString()
                c == '\\' && i + 1 < json.length -> {
                    when (val n = json[i + 1]) {
                        'n' -> sb.append('\n')
                        't' -> sb.append('\t')
                        'r' -> sb.append('\r')
                        'u' -> { sb.append(json.substring(i + 2, i + 6).toInt(16).toChar()); i += 4 }
                        else -> sb.append(n)
                    }
                    i += 2
                    continue
                }
                else -> sb.append(c)
            }
            i++
        }
        return sb.toString()
    }
}
