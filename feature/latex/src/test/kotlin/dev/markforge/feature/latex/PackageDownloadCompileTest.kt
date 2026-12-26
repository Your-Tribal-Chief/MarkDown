package dev.markforge.feature.latex

import dev.markforge.core.model.CompileResult
import dev.markforge.feature.latex.engine.PackageDownloads
import dev.markforge.feature.latex.engine.TexPackages
import dev.markforge.feature.latex.project.LatexProjectStore
import dev.markforge.feature.latex.project.ProjectSources
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * End to end, in CI (MF_NET_TEST=1 and MF_TEX_SMOKE=1): common kinds of documents (ACM, IEEE,
 * Springer LNCS, Elsevier, a report with T1 fonts, pgfplots, biblatex, a XeLaTeX-only document)
 * are compiled by the shipped engine through the app's own engine page and worker
 * (tools/texsmoke/compile.mjs), with the app's download loop (PackageDownloads + TexPackages)
 * fetching what each needs from TeX Live 2023. One package folder is shared, as on a phone.
 *
 * Writes each document's final log and a report to build/texpkg-check/ (CI publishes them).
 */
class PackageDownloadCompileTest {
    private class Doc(val name: String, val tex: String, val expectPdf: Boolean = true, val check: (PackageDownloads.Outcome) -> String? = { null })

    private val docs = listOf(
        Doc(
            "acm",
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
            """,
        ),
        Doc(
            "ieee",
            """
            \documentclass[conference]{IEEEtran}
            \usepackage{cite}
            \usepackage{amsmath,amssymb,amsfonts}
            \usepackage{algorithmic}
            \usepackage{graphicx}
            \usepackage{textcomp}
            \usepackage{xcolor}
            \begin{document}
            \title{A Conference Paper}
            \author{\IEEEauthorblockN{Ada Lovelace}\IEEEauthorblockA{BUET, Dhaka}}
            \maketitle
            \begin{abstract}Abstract.\end{abstract}
            \begin{IEEEkeywords}phones, TeX\end{IEEEkeywords}
            \section{Introduction}
            Text ${'$'}E=mc^2${'$'}.
            \begin{algorithmic}\STATE ${'$'}x \gets 1${'$'}\end{algorithmic}
            \end{document}
            """,
        ),
        Doc(
            "springer-lncs",
            """
            \documentclass[runningheads]{llncs}
            \usepackage{graphicx}
            \begin{document}
            \title{A Springer Paper}
            \author{Ada Lovelace}
            \institute{BUET, Dhaka, Bangladesh}
            \maketitle
            \begin{abstract}Abstract.\keywords{TeX \and phones}\end{abstract}
            \section{Introduction}Text.
            \end{document}
            """,
        ),
        Doc(
            "elsevier",
            """
            \documentclass[preprint,12pt]{elsarticle}
            \usepackage{amssymb}
            \begin{document}
            \begin{frontmatter}
            \title{An Elsevier Article}
            \author{Ada Lovelace}
            \affiliation{organization={BUET}, city={Dhaka}, country={Bangladesh}}
            \begin{abstract}Abstract.\end{abstract}
            \end{frontmatter}
            \section{Introduction}Text.
            \end{document}
            """,
        ),
        Doc(
            "report-t1-fonts",
            """
            \documentclass[12pt]{report}
            \usepackage[T1]{fontenc}
            \usepackage{microtype}
            \begin{document}
            \chapter{One}Hello \textbf{bold}, \textsf{sans}, \texttt{mono}.
            \end{document}
            """,
            check = { if (it.usedLatinModern) null else "expected the Latin Modern fallback" },
        ),
        Doc(
            "capstone-report",
            """
            \documentclass[12pt,a4paper]{report}
            \usepackage[margin=1in]{geometry}
            \usepackage{fancyhdr,titlesec,setspace,tocloft,listings,caption,subcaption,float,booktabs,multirow,enumitem,xcolor}
            \usepackage[numbers]{natbib}
            \usepackage{hyperref}
            \pagestyle{fancy}
            \begin{document}
            \tableofcontents
            \chapter{Introduction}
            \onehalfspacing Text with a table.
            \begin{table}[H]\centering\begin{tabular}{ll}\toprule A & B\\\bottomrule\end{tabular}\caption{T}\end{table}
            \begin{lstlisting}[language=Python]
            print("hi")
            \end{lstlisting}
            \end{document}
            """,
        ),
        Doc(
            "pgfplots",
            """
            \documentclass{article}
            \usepackage{pgfplots}
            \pgfplotsset{compat=1.18}
            \begin{document}
            \begin{tikzpicture}\begin{axis}\addplot {x^2};\end{axis}\end{tikzpicture}
            \end{document}
            """,
        ),
        Doc(
            "biblatex-biber",
            """
            \documentclass{article}
            \usepackage[backend=biber,style=ieee]{biblatex}
            \begin{filecontents}[overwrite]{r.bib}
            @article{k, author={Ada Lovelace}, title={Notes}, journaltitle={J}, date={1843}}
            \end{filecontents}
            \addbibresource{r.bib}
            \begin{document}
            Biber can't run on the phone; BibTeX resolves this \cite{k} instead.
            \printbibliography
            \end{document}
            """,
            check = { if ("Citation 'k'" in it.result.log.substringAfterLast("=== pdflatex pass")) "the citation stayed unresolved" else null },
        ),
        Doc(
            "xelatex-only",
            """
            \documentclass{article}
            \usepackage{fontspec}
            \setmainfont{Noto Serif}
            \begin{document}Hello\end{document}
            """,
            expectPdf = false,
            check = { o ->
                when {
                    o.problems.none { it === PackageDownloads.XETEX_PROBLEM } -> "expected the XeLaTeX explanation"
                    o.downloaded.isNotEmpty() -> "downloaded ${o.downloaded} for a XeLaTeX document"
                    else -> null
                }
            },
        ),
    )

    /** A student report with the packages of real capstone templates, chapters and a missing image. */
    private val capstone = Doc("capstone-zip", "", check = { o ->
        val last = o.result.log.substringAfterLast("=== pdflatex pass")
        when {
            o.rounds > 4 -> "took ${o.rounds} rounds: packages should be found before the first compile"
            "undefined references" in last || Regex("Citation .* undefined").containsMatchIn(last) -> "references stayed unresolved"
            Regex("(?m)^\\S+\\.\\w+:\\d+: ").findAll(last).count() != 1 -> "expected only the missing image's error"
            else -> null
        }
    })

    @Test fun commonDocumentsCompileAfterDownloadingTheirPackages() {
        assumeTrue("set MF_NET_TEST=1 and MF_TEX_SMOKE=1 to run", System.getenv("MF_NET_TEST") == "1" && System.getenv("MF_TEX_SMOKE") == "1")
        val root = File(System.getProperty("markforge.root"))
        val bundle = File(System.getProperty("markforge.texbundle"))
        val out = File(root, "feature/latex/build/texpkg-check").apply { deleteRecursively(); mkdirs() }
        val driver = File(root, "feature/latex/src/main/assets/tex")
        // As LatexModule.kt sets it up on the phone.
        val packages = TexPackages(
            File(out, "tex_packages"),
            shippedIndex = { File(driver, "index-tl2023.tsv.xz").inputStream() },
            bundledNames = { File(bundle, "bundled.txt").readLines().toSet() + TexPackages.pgfNames(File(driver, "pgf.index.json").readText()) },
        )
        val report = StringBuilder()
        val failures = ArrayList<String>()
        // The capstone report goes in as a .zip, like a project from Overleaf.
        val store = LatexProjectStore(File(out, "projects"))
        for (doc in docs + capstone) {
            val project: File
            val main: String
            if (doc === capstone) {
                val zip = java.io.ByteArrayOutputStream()
                java.util.zip.ZipOutputStream(zip).use { z ->
                    val base = File(root, "tools/devicesmoke")
                    File(base, "capstone-report").walkTopDown().filter { it.isFile }.forEach { f ->
                        z.putNextEntry(java.util.zip.ZipEntry(f.relativeTo(base).invariantSeparatorsPath))
                        z.write(f.readBytes())
                        z.closeEntry()
                    }
                }
                val imported = store.importZipProject("capstone") { zip.toByteArray().inputStream() }.first
                project = File(imported.rootPath)
                main = imported.mainFile
            } else {
                project = File(out, doc.name).apply { mkdirs() }
                File(project, "main.tex").writeText(doc.tex.trimIndent())
                main = "main.tex"
            }
            val pdf = File(project, main.removeSuffix(".tex") + ".pdf")
            report.append("== ${doc.name}\n")
            var round = 0
            val started = System.currentTimeMillis()
            val outcome = PackageDownloads.compile(
                packages, ProjectSources.texts(project), ProjectSources.names(project),
                progress = { synchronized(report) { report.append("  ").append(it).append('\n') } },
            ) { preamble, stopOnMissing ->
                round++
                pdf.delete()
                val t0 = System.currentTimeMillis()
                val builder = ProcessBuilder(
                    "node", File(root, "tools/texsmoke/compile.mjs").absolutePath, bundle.absolutePath,
                    driver.absolutePath, project.absolutePath, main, packages.treeDir.absolutePath,
                    File(project, ".extras").apply { writeText(packages.files().joinToString("\n")) }.absolutePath,
                ).directory(File(root, "tools/texsmoke")).redirectError(File(project, "compile-$round.stderr.txt"))
                builder.environment()["MF_PREAMBLE"] = preamble
                builder.environment()["MF_STOP_ON_MISSING"] = if (stopOnMissing) "1" else "0"
                val process = builder.start()
                val json = process.inputStream.bufferedReader().readText()
                check(process.waitFor(20, TimeUnit.MINUTES)) { "compile timed out" }
                val log = jsonString(json, "fullLog").ifEmpty { json }
                File(project, "compile-$round.log").writeText(log)
                val exit = Regex("\"exitCode\":(-?\\d+)").find(json)?.groupValues?.get(1)?.toInt() ?: -1
                report.append("  round $round: exit $exit, ${(System.currentTimeMillis() - t0) / 1000} s${if (preamble.isNotEmpty()) ", preamble $preamble" else ""}\n")
                CompileResult(success = pdf.isFile, pdfPath = null, log = log, diagnostics = emptyList(), passes = 0, durationMs = 0, partial = "\"stoppedOnMissing\":true" in json)
            }
            val ok = outcome.result.success == doc.expectPdf
            val extra = doc.check(outcome)
            report.append(
                "  -> ${if (outcome.result.success) "PDF" else "no PDF"} in ${(System.currentTimeMillis() - started) / 1000} s, downloaded ${outcome.downloaded}, " +
                    "latin modern ${outcome.usedLatinModern}, problems ${outcome.problems.map { it.message }}" +
                    (if (!outcome.result.success) ", still missing ${TexPackages.missingFiles(outcome.result.log)}" else "") + "\n",
            )
            if (!ok || extra != null) {
                failures += "${doc.name}: ${extra ?: if (doc.expectPdf) "no PDF" else "unexpected PDF"}"
                report.append("  FAILED. Errors in the last log:\n")
                outcome.result.log.lines().filter { it.startsWith("!") || (it.contains(".tex:") && it.contains("rror")) }.take(8)
                    .forEach { report.append("    ").append(it).append('\n') }
            }
        }
        report.append("installed: ${packages.installed()} (${packages.sizeBytes() / 1_000_000} MB)\n")
        File(out, "report.txt").writeText(report.toString())
        println(report)
        assertTrue("documents that didn't behave: $failures\n$report", failures.isEmpty())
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
