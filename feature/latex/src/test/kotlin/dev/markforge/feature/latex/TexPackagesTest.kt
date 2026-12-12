package dev.markforge.feature.latex

import dev.markforge.feature.latex.engine.TarReader
import dev.markforge.feature.latex.engine.TexPackages
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

class TexPackagesTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun missingFilesAreFoundInRealLogs() {
        val log = """
            ! LaTeX Error: File `acmart.cls' not found.
            Type X to quit or <RETURN> to proceed,
            ./main.tex:2: Emergency stop.
            ! LaTeX Error: File `figure1.png' not found.
            ! Package fontenc Error: Encoding file `t2aenc.def' not found.
            ! Font T1/LinuxLibertineT-TLF/m/n/10=LinLibertineT-tlf-t1 at 10.0pt not loadable: Metric (TFM) file not found.
            kpathsea: Running mktextfm ntx-Regular-tlf-t1
            !pdfTeX error: pdflatex (file zi4r.pfb): cannot open Type 1 font file for reading
            I couldn't open style file ACM-Reference-Format.bst
            ! I can't find file `chapters/intro'.
            ! Package pgf Error: File `tikzlibrarycd.code.tex' not found.
        """.trimIndent()
        assertEquals(
            listOf("acmart.cls", "t2aenc.def", "tikzlibrarycd.code.tex", "LinLibertineT-tlf-t1.tfm", "ntx-Regular-tlf-t1.tfm", "zi4r.pfb", "ACM-Reference-Format.bst"),
            TexPackages.missingFiles(log),
        )
    }

    @Test fun aMissingTexFileIsFetchedOnlyWhenAPackageAskedForIt() {
        val fromPackage = "(./main.tex (/mfextra/texmf-dist/tex/latex/newtx/newtxmath.sty (/texlive/texmf-dist/tex/latex/base/ifthen.sty)\n" +
            "! LaTeX Error: File `binhex.tex' not found.\n"
        assertEquals(listOf("binhex.tex"), TexPackages.missingFiles(fromPackage))
        val fromProject = "(./main.tex (/texlive/texmf-dist/tex/latex/base/article.cls (/texlive/texmf-dist/tex/latex/base/size10.clo))\n" +
            "(./chapters/one.tex\n! LaTeX Error: File `chapter2.tex' not found.\n"
        assertTrue(TexPackages.missingFiles(fromProject).isEmpty())
        assertTrue(TexPackages.missingFiles("(./main.tex\n! LaTeX Error: File `intro.tex' not found.").isEmpty())
    }

    @Test fun classesThatOnlyWarnAreUnderstood() {
        // acmart checks with \IfFileExists and falls back with a warning instead of an error.
        val log = """
            Class acmart Warning: You do not have the libertine package installed.  Please
            (acmart)              upgrade your TeX on input line 852.
            Class acmart Warning: You do not have the inconsolata (zi4.sty) package
            (acmart)              installed.  Please upgrade your TeX on input line 855.
            Class acmart Warning: You do not have the newtxmath package installed.
            (acmart)              Please upgrade your TeX on input line 858.
        """.trimIndent()
        assertEquals(listOf("newtxmath.sty", "libertine.sty", "zi4.sty"), TexPackages.missingFiles(log).sorted().let { listOf("newtxmath.sty", "libertine.sty", "zi4.sty").filter(it::contains) })
        assertEquals(setOf("libertine.sty", "zi4.sty", "newtxmath.sty"), TexPackages.missingFiles(log).toSet())
    }

    @Test fun bitmapOnlyComputerModernFallsBackToLatinModern() {
        val log = "LaTeX Font Info:    Checking defaults for T1/cmr/m/n on input line 2.\n" +
            "!pdfTeX error: /bin/busytex (file ectt1200): Font ectt1200 at 600 not found\n" +
            "kpathsea: Running mktexpk --mfmode / --bdpi 600 --mag 1+0/600 --dpi 600 ectt1200\n"
        assertEquals(TexPackages.LATIN_MODERN, TexPackages.fontFallback(log))
        // mktexpk's arguments aren't file names.
        assertTrue(TexPackages.missingFiles(log).isEmpty())
        assertNull(TexPackages.fontFallback("T1/lmr/m/n ok"))
    }

    @Test fun xelatexDocumentsAreRecognised() {
        val log = "/texmf/texmf-dist/tex/latex/fontspec/fontspec.sty:45: Fatal Package fontspec Er\n" +
            "ror: The fontspec package requires either XeTeX or\n(fontspec)                      LuaTeX.\n"
        assertTrue(TexPackages.needsXeOrLuaTeX(log))
        assertFalse(TexPackages.needsXeOrLuaTeX("! LaTeX Error: File `acmart.cls' not found."))
    }

    @Test fun wrappedLogLinesAreJoined() {
        // TeX breaks log lines after 79 characters.
        val first = "! LaTeX Error: File `a-really-long-package-name-that-wraps-at-the-log-width-abc"
        assertEquals(79, first.length)
        val log = first + "\nd.sty' not found.\n"
        assertEquals(listOf("a-really-long-package-name-that-wraps-at-the-log-width-abcd.sty"), TexPackages.missingFiles(log))
    }

    @Test fun tlpdbBecomesAFileIndex() {
        val tlpdb = """
            name acmart
            category Package
            revision 64967
            relocated 1
            runfiles size=40
             RELOC/bibtex/bst/acmart/ACM-Reference-Format.bst
             RELOC/tex/latex/acmart/acmart.cls
            docfiles size=900
             texmf-dist/doc/latex/acmart/acmart.pdf details="Package documentation"
            catalogue-ctan /macros/latex/contrib/acmart

            name libertine
            category Package
            runfiles size=900
             texmf-dist/fonts/tfm/public/libertine/LinLibertineT-tlf-t1.tfm
             texmf-dist/fonts/opentype/public/libertine/LinLibertine_R.otf
             texmf-dist/fonts/map/dvips/libertine/libertine.map
             texmf-dist/tex/latex/libertine/libertine.sty

            name collection-latexextra
            category Collection
            depend acmart

            name pdftex.x86_64-linux
            binfiles arch=x86_64-linux size=1
             bin/x86_64-linux/pdftex
        """.trimIndent()
        val out = StringBuilder()
        TexPackages.buildIndex(tlpdb.reader().buffered(), out)
        assertEquals(
            listOf(
                "ACM-Reference-Format.bst\tacmart", "acmart.cls\tacmart",
                "LinLibertineT-tlf-t1.tfm\tlibertine", "libertine.map\tlibertine", "libertine.sty\tlibertine",
            ),
            out.toString().trim().lines(),
        )
    }

    private fun tar(posix: Boolean, vararg entries: Pair<String, ByteArray?>): ByteArray {
        val bytes = ByteArrayOutputStream()
        TarArchiveOutputStream(bytes).use { t ->
            t.setLongFileMode(if (posix) TarArchiveOutputStream.LONGFILE_POSIX else TarArchiveOutputStream.LONGFILE_GNU)
            entries.forEach { (name, data) ->
                val e = TarArchiveEntry(name)
                if (data != null) e.size = data.size.toLong()
                t.putArchiveEntry(e)
                data?.let(t::write)
                t.closeArchiveEntry()
            }
        }
        return bytes.toByteArray()
    }

    private val longPath = "texmf-dist/tex/latex/somepackage/" + "deep/".repeat(25) + "file-with-a-long-name.sty"

    @Test fun runtimeFilesAreExtractedAndTheRestSkipped() {
        // Relocatable packages are archived relative to texmf-dist; the others with the prefix.
        for ((posix, root) in listOf(false to "texmf-dist/", true to "texmf-dist/", false to "", true to "")) {
            val archive = tar(
                posix,
                "${root}tex/latex/acmart/" to null,
                "${root}tex/latex/acmart/acmart.cls" to "\\ProvidesClass{acmart}".toByteArray(),
                "${root}fonts/type1/public/libertine/LinLibertineT.pfb" to ByteArray(3000) { it.toByte() },
                "${root}fonts/opentype/public/libertine/LinLibertine_R.otf" to ByteArray(10),
                "${root}doc/latex/acmart/acmart.pdf" to ByteArray(10),
                "${root}source/latex/acmart/acmart.dtx" to ByteArray(10),
                "tlpkg/tlpobj/acmart.tlpobj" to ByteArray(10),
                root + longPath.removePrefix("texmf-dist/") to "x".toByteArray(),
            )
            val dest = tmp.newFolder()
            val added = ArrayList<String>()
            TexPackages.extractRunfiles(ByteArrayInputStream(archive), dest, added)
            assertEquals(
                setOf("tex/latex/acmart/acmart.cls", "fonts/type1/public/libertine/LinLibertineT.pfb", longPath.removePrefix("texmf-dist/")),
                added.toSet(),
            )
            assertEquals(3000L, File(dest, "fonts/type1/public/libertine/LinLibertineT.pfb").length())
            assertFalse(File(dest, "doc").exists() || File(dest, "fonts/opentype").exists())
        }
    }

    @Test fun tarReaderSeesEveryEntry() {
        val names = ArrayList<String>()
        TarReader.forEach(ByteArrayInputStream(tar(false, "a/" to null, "a/b.txt" to "hi".toByteArray(), longPath to ByteArray(1)))) { path, _, isFile, data ->
            names += path + (if (isFile) ":" + data.readBytes().size else "/")
        }
        assertEquals(listOf("a//", "a/b.txt:2", "$longPath:1"), names)
    }

    @Test fun lookupUsesTheIndexAndInstallKeepsAPackageList() {
        val root = tmp.newFolder("pkgs")
        File(root, "index-tl2023.tsv").writeText("acmart.cls\tacmart\nlibertine.sty\tlibertine\n")
        val packages = TexPackages(root)
        assertEquals("acmart", packages.packageFor("acmart.cls"))
        assertNull(packages.packageFor("nothing.sty"))
        assertEquals("", packages.version())
        assertTrue(packages.files().isEmpty())
    }

    /** Real download from TeX Live 2023 (CI, with MF_NET_TEST=1): IEEEtran isn't bundled. */
    @Test fun downloadsARealPackage() {
        assumeTrue("set MF_NET_TEST=1 to run", System.getenv("MF_NET_TEST") == "1")
        val packages = TexPackages(tmp.newFolder("net"))
        val ieee = packages.packageFor("IEEEtran.cls")
        val index = File(packages.root, "index-tl2023.tsv")
        assertEquals("index has ${index.length()} bytes, starts: ${index.readText().take(300)}", "ieeetran", ieee)
        assertEquals("acmart", packages.packageFor("acmart.cls"))
        assertTrue(packages.install("ieeetran") > 0)
        assertTrue(File(packages.treeDir, "tex/latex/ieeetran/IEEEtran.cls").isFile)
        assertTrue(packages.files().contains("tex/latex/ieeetran/IEEEtran.cls"))
        assertEquals(listOf("ieeetran"), packages.installed())
        assertTrue(packages.version().isNotEmpty())
        println("TeX package download OK: ${packages.files().size} files, ${packages.sizeBytes()} bytes")
    }
}
