package dev.markforge.feature.latex

import dev.markforge.feature.latex.engine.PackageDownloads
import dev.markforge.feature.latex.engine.TexDependencies
import dev.markforge.feature.latex.engine.TexPackages
import dev.markforge.core.model.CompileResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.InputStream

class TexDependenciesTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun findsWhatAProjectAsksFor() {
        val source = """
            \documentclass[12pt]{report} % \usepackage{notthis}
            \usepackage[style={ieee}, backend=biber]{biblatex}
            \usepackage{newtxtext, newtxmath ,
              pgfgantt}
            \usepackage[main=english,bengali]{babel}
            \usepackage[LGR,T1]{fontenc}
            \usetikzlibrary{calc,arrows.meta}
            \usetheme{metropolis}
            \bibliographystyle{IEEEtran}
            100\% \RequirePackage{a_b}
            \input{chapters/one}
        """.trimIndent()
        assertEquals(
            setOf(
                "report.cls", "biblatex.sty", "ieee.bbx", "ieee.cbx", "newtxtext.sty", "qtmr.pfb", "newtxmath.sty", "pgfgantt.sty", "babel.sty", "bengali.ldf",
                "english.ldf", "fontenc.sty", "lgrenc.def", "t1enc.def", "tikzlibrarycalc.code.tex", "tikzlibraryarrows.meta.code.tex",
                "beamerthememetropolis.sty", "IEEEtran.bst", "a_b.sty",
            ),
            TexDependencies.requested(source),
        )
    }

    @Test fun inAPackageOnlyUnconditionalRequestsCount() {
        val source = "\\RequirePackage{xkeyval}\n\\ifxetex\n  \\RequirePackage{fontspec}\n\\fi\n\\input binhex\n"
        assertEquals(setOf("xkeyval.sty", "binhex.tex"), TexDependencies.requested(source, fromPackage = true))
    }

    /** Package archives and an index in memory; counts what is fetched. */
    private inner class FakeNet(val packages: Map<String, Map<String, String>>) : TexPackages.Http() {
        val fetched = java.util.Collections.synchronizedList(ArrayList<String>())
        override fun open(url: String): InputStream {
            if (url.endsWith(".sha512")) return "x".byteInputStream()
            val name = url.substringAfter("/archive/", "").removeSuffix(".tar.xz")
            val files = packages[name] ?: throw IOException("HTTP 404 for $url")
            fetched += name
            val bytes = java.io.ByteArrayOutputStream()
            org.tukaani.xz.XZOutputStream(bytes, org.tukaani.xz.LZMA2Options(0)).use { xz ->
                org.apache.commons.compress.archivers.tar.TarArchiveOutputStream(xz).use { t ->
                    files.forEach { (path, text) ->
                        t.putArchiveEntry(org.apache.commons.compress.archivers.tar.TarArchiveEntry(path).apply { size = text.length.toLong() })
                        t.write(text.toByteArray())
                        t.closeArchiveEntry()
                    }
                }
            }
            return bytes.toByteArray().inputStream()
        }
    }

    private fun packages(net: FakeNet): TexPackages {
        val index = net.packages.filterKeys { it != "newer" }.flatMap { (p, f) -> f.keys.map { it.substringAfterLast('/') + "\t" + p } }.joinToString("\n", prefix = "other.sty\tother\n")
        val xz = java.io.ByteArrayOutputStream().also { b -> org.tukaani.xz.XZOutputStream(b, org.tukaani.xz.LZMA2Options(0)).use { it.write(index.toByteArray()) } }
        return TexPackages(File(tmp.root, "pk"), net, { xz.toByteArray().inputStream() }, { setOf("article.cls", "amsmath.sty") })
    }

    private fun result(log: String, pdf: Boolean, partial: Boolean = false) =
        CompileResult(success = pdf, pdfPath = null, log = log, diagnostics = emptyList(), passes = 1, durationMs = 1, partial = partial)

    @Test fun everythingIsDownloadedBeforeTheFirstCompile() {
        val net = FakeNet(
            mapOf(
                "one" to mapOf("tex/latex/one/one.sty" to "\\RequirePackage{deep}\n\\RequirePackage{amsmath}\n"),
                "deep" to mapOf("tex/latex/deep/deep.sty" to "% nothing\n"),
                "two" to mapOf("tex/latex/two/two.sty" to ""),
            ),
        )
        var compiles = 0
        val o = PackageDownloads.compile(packages(net), sequenceOf("\\documentclass{article}\\usepackage{one,two,amsmath,mine}"), setOf("mine.sty"), progress = {}) { _, _ ->
            compiles++
            assertEquals(setOf("one", "deep", "two"), net.fetched.toSet())
            result("fine", pdf = true)
        }
        assertEquals(1, compiles)
        assertTrue(o.result.success)
    }

    @Test fun aPackageNewerThanTheEngineComesFromTheCurrentTexLive() {
        val net = FakeNet(mapOf("newer" to mapOf("tex/latex/newer/newer.sty" to "")))
        var compiles = 0
        val o = PackageDownloads.compile(packages(net), sequenceOf("\\usepackage{newer}"), emptySet(), progress = {}) { _, _ ->
            if (++compiles == 1) result("! LaTeX Error: File `newer.sty' not found.", pdf = false, partial = true) else result("fine", pdf = true)
        }
        assertTrue(o.result.success)
        assertEquals(listOf("newer"), o.downloaded)
    }

    @Test fun aFileNobodyHasEndsInACompileThatGoesOnWithoutIt() {
        val stops = ArrayList<Boolean>()
        val o = PackageDownloads.compile(packages(FakeNet(emptyMap())), sequenceOf(""), emptySet(), progress = {}) { _, stop ->
            stops += stop
            result("! LaTeX Error: File `nowhere.sty' not found.", pdf = !stop, partial = stop)
        }
        assertEquals(listOf(true, false), stops)
        assertTrue(o.result.success)
    }

    @Test fun fontsWithoutGlyphsAreLookedUpByTheirFiles() {
        val log = "!pdfTeX error: /bin/busytex (file t1xtt): Font t1xtt at 720 not found\n!pdfTeX error (file ecrm1000): Font ecrm1000 at 600 not found\n"
        assertEquals(listOf("t1xtt"), TexPackages.fontsWithoutGlyphs(log))
        assertFalse(TexPackages.needsXeOrLuaTeX(log))
        assertTrue(TexPackages.needsXeOrLuaTeX("Class awesome-cv Error: LuaLaTeX is required."))
    }

    @Test fun onlyTheProjectsPackagesAreHandedToTheEngine() {
        val net = FakeNet(mapOf("one" to mapOf("tex/latex/one/one.sty" to ""), "two" to mapOf("tex/latex/two/two.sty" to ""), "font" to mapOf("fonts/tfm/font/f8r.tfm" to "x")))
        val pk = packages(net)
        PackageDownloads.compile(pk, sequenceOf("\\usepackage{one}"), emptySet(), progress = {}) { _, _ -> result("fine", pdf = true) }
        assertEquals(listOf("tex/latex/one/one.sty"), pk.files())
        // Another project: "one" stays on the phone but isn't loaded; the font only TeX asks for is.
        var compiles = 0
        val o = PackageDownloads.compile(pk, sequenceOf("\\usepackage{two}"), emptySet(), progress = {}) { _, _ ->
            if (++compiles == 1) result("! Font T1/f=f8r at 10.0pt not loadable: Metric (TFM) file not found.", pdf = true, partial = true) else result("fine", pdf = true)
        }
        assertEquals(setOf("two", "font"), o.packages)
        assertEquals(listOf("fonts/tfm/font/f8r.tfm", "tex/latex/two/two.sty"), pk.files())
        // Next time it is known from the start; a font that is on the phone is used without a download.
        val before = net.fetched.size
        val again = PackageDownloads.compile(pk, sequenceOf("\\usepackage{one}"), emptySet(), known = o.packages, progress = {}) { _, _ -> result("fine", pdf = true) }
        assertEquals(setOf("two", "font", "one"), again.packages)
        assertEquals(before, net.fetched.size)
    }

    @Test fun aFontMicrotypeCantStretchIsFoundWithExpansionOff() {
        val net = FakeNet(mapOf("gyre" to mapOf("fonts/type1/gyre/qplr.pfb" to "x")))
        val preambles = ArrayList<String>()
        val o = PackageDownloads.compile(packages(net), sequenceOf(""), emptySet(), progress = {}) { preamble, _ ->
            preambles += preamble
            when {
                net.fetched.isNotEmpty() -> result("fine", pdf = true)
                preamble.isEmpty() -> result("pdfTeX error (font expansion): auto expansion is only possible with scalable fonts.", pdf = false)
                else -> result("!pdfTeX error: /bin/busytex (file qplr): Font qplr at 600 not found", pdf = false, partial = true)
            }
        }
        assertTrue(o.result.success)
        assertEquals(listOf("", TexPackages.NO_EXPANSION, ""), preambles)
    }
}
