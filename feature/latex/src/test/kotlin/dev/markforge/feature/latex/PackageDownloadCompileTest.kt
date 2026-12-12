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
            \usepackage[backend=biber,style=numeric]{biblatex}
            \begin{document}
            Biber can't run on the phone, so citations stay unresolved, but the PDF is made.
            \end{document}
            """,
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

    @Test fun commonDocumentsCompileAfterDownloadingTheirPackages() {
        assumeTrue("set MF_NET_TEST=1 and MF_TEX_SMOKE=1 to run", System.getenv("MF_NET_TEST") == "1" && System.getenv("MF_TEX_SMOKE") == "1")
        val root = File(System.getProperty("markforge.root"))
        val bundle = File(System.getProperty("markforge.texbundle"))
        val out = File(root, "feature/latex/build/texpkg-check").apply { deleteRecursively(); mkdirs() }
        val packages = TexPackages(File(out, "tex_packages"))
        val report = StringBuilder()
        val failures = ArrayList<String>()
        for (doc in docs) {
            val project = File(out, doc.name).apply { mkdirs() }
            File(project, "main.tex").writeText(doc.tex.trimIndent())
            report.append("== ${doc.name}\n")
            var round = 0
            val started = System.currentTimeMillis()
            val outcome = PackageDownloads.compile(packages, progress = { report.append("  ").append(it).append('\n') }) { preamble ->
                round++
                File(project, "main.pdf").delete()
                val t0 = System.currentTimeMillis()
                val builder = ProcessBuilder(
                    "node", File(root, "tools/texsmoke/compile.mjs").absolutePath, bundle.absolutePath,
                    File(root, "feature/latex/src/main/assets/tex").absolutePath, project.absolutePath, "main.tex", packages.treeDir.absolutePath,
                ).directory(File(root, "tools/texsmoke")).redirectError(File(project, "compile-$round.stderr.txt"))
                builder.environment()["MF_PREAMBLE"] = preamble
                val process = builder.start()
                val json = process.inputStream.bufferedReader().readText()
                check(process.waitFor(20, TimeUnit.MINUTES)) { "compile timed out" }
                val log = jsonString(json, "fullLog").ifEmpty { json }
                File(project, "compile-$round.log").writeText(log)
                val exit = Regex("\"exitCode\":(-?\\d+)").find(json)?.groupValues?.get(1)?.toInt() ?: -1
                report.append("  round $round: exit $exit, ${(System.currentTimeMillis() - t0) / 1000} s${if (preamble.isNotEmpty()) ", preamble $preamble" else ""}\n")
                CompileResult(success = exit == 0 && File(project, "main.pdf").isFile, pdfPath = null, log = log, diagnostics = emptyList(), passes = 0, durationMs = 0)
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
