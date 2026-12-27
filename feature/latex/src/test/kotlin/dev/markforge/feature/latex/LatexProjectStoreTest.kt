package dev.markforge.feature.latex

import dev.markforge.core.model.LatexFileKind
import dev.markforge.feature.latex.project.CompileManifest
import dev.markforge.feature.latex.project.GraphicsPath
import dev.markforge.feature.latex.project.LatexProjectStore
import dev.markforge.feature.latex.project.LatexTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream

class LatexProjectStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val store by lazy { LatexProjectStore(File(tmp.root, "latex_projects")) }
    private val template = mapOf("main.tex" to "\\documentclass{article}\\begin{document}x\\end{document}".toByteArray(), "refs.bib" to ByteArray(0))

    @Test fun createListRenameDelete() {
        val a = store.create("Thesis: draft?", template)
        assertEquals("Thesis_ draft_", a.name)
        val b = store.create("Thesis: draft?", template)
        assertEquals("Thesis_ draft_ (2)", b.name)
        assertEquals(2, store.list().size)
        assertTrue(File(a.rootPath, "images").isDirectory)
        assertEquals("main.tex", a.mainFile)

        val renamed = store.rename(a, "Final thesis")
        assertEquals("Final thesis", renamed.name)
        assertTrue(store.delete(renamed))
        assertEquals(listOf(b.name), store.list().map { it.name })
    }

    @Test fun projectNamesCannotEscapeTheRoot() {
        store.create("ok", template)
        assertEquals(null, store.get(".."))
        assertEquals(null, store.get("../../etc"))
        // Whatever the input, the resolved folder stays inside the projects root.
        listOf("..", "../../etc", "a/../../b", "/abs").forEach { name ->
            store.projectDir(name)?.let { assertTrue(it.canonicalPath.startsWith(store.root.canonicalPath + File.separator)) }
        }
    }

    @Test fun fileCrudAndTree() {
        val p = store.create("p", template)
        assertEquals("sections/intro.tex", store.createFile(p, "sections/intro.tex", "Hi"))
        store.createFolder(p, "figs")
        assertThrows(IllegalArgumentException::class.java) { store.createFile(p, "evil.sh") }
        assertThrows(IllegalArgumentException::class.java) { store.createFile(p, "../outside.tex") }
        assertThrows(IOException::class.java) { store.createFile(p, "main.tex") }

        val tree = store.tree(p).map { it.relativePath }
        assertTrue(tree.containsAll(listOf("main.tex", "refs.bib", "sections", "sections/intro.tex", "figs", "images")))
        assertTrue(store.tree(p).first { it.relativePath == "sections" }.isDirectory)

        store.write(p, "sections/intro.tex", "Hello বাংলা")
        assertEquals("Hello বাংলা", store.read(p, "sections/intro.tex"))
        assertFalse(File(p.rootPath, "sections/.intro.tex.saving").exists())

        assertEquals("sections/chapter1.tex", store.renameFile(p, "sections/intro.tex", "chapter1.tex"))
        assertTrue(store.deleteFile(p, "sections"))
        assertFalse(File(p.rootPath, "sections").exists())
        assertThrows(IOException::class.java) { store.read(p, "../../x") }
    }

    @Test fun importNeverOverwritesAndMainFileCanBeChosen() {
        val p = store.create("p", template)
        val one = store.importFile(p, "images", "plot.png", byteArrayOf(1, 2))
        val two = store.importFile(p, "images", "plot.png", byteArrayOf(3))
        assertEquals("images/plot.png", one)
        assertEquals("images/plot (2).png", two)
        assertEquals(LatexFileKind.IMAGE, store.tree(p).first { it.relativePath == one }.kind)

        store.createFile(p, "thesis.tex", "\\documentclass{book}")
        store.setMainFile(p, "thesis.tex")
        assertEquals("thesis.tex", store.get("p")!!.mainFile)
        assertEquals("thesis.pdf", store.outputPdf(store.get("p")!!).name)
        assertEquals("final.tex", store.renameFile(store.get("p")!!, "thesis.tex", "final.tex"))
        assertEquals("final.tex", store.get("p")!!.mainFile)
    }

    @Test fun mainFileDetectionWithoutMainTex() {
        val p = store.create("p", mapOf("notes.tex" to "plain".toByteArray(), "paper.tex" to "\\documentclass{article}".toByteArray()))
        assertEquals("paper.tex", p.mainFile)
    }

    @Test fun buildFilesAreCleanedAndExcludedFromCompileAndZip() {
        val p = store.create("p", template)
        listOf("main.aux", "main.log", "main.toc", "main.pdf").forEach { File(p.rootPath, it).writeText("x") }
        val entries = CompileManifest.entries(store.tree(p), p.mainFile).map { it.path }
        assertFalse(entries.any { it.endsWith(".aux") || it.endsWith(".log") || it == "main.pdf" })
        assertTrue("main.tex" in entries && "refs.bib" in entries && "images" in entries)

        val zip = ByteArrayOutputStream().also { store.exportZip(p, it) }
        val names = ZipInputStream(zip.toByteArray().inputStream()).use { z -> generateSequence { z.nextEntry?.name }.toList() }
        assertTrue("p/main.tex" in names)
        assertFalse(names.any { it.endsWith(".aux") || it.endsWith(".log") })

        assertEquals(3, store.cleanBuildFiles(p))
        assertTrue(File(p.rootPath, "main.pdf").exists())
    }

    @Test fun manifestJsonMarksTextAndBinary() {
        val p = store.create("p", template)
        store.importFile(p, "images", "a.png", byteArrayOf(0))
        val json = CompileManifest.toJson(CompileManifest.entries(store.tree(p), "main.tex"), "main.tex", 4)
        assertTrue(json.startsWith("""{"main":"main.tex","maxPasses":4,"files":["""))
        assertTrue(json.contains("""{"path":"images/a.png","text":false,"dir":false}"""))
        assertTrue(json.contains("""{"path":"main.tex","text":true,"dir":false}"""))
        assertTrue(json.contains("""{"path":"images","text":false,"dir":true}"""))
        assertEquals("\"a\\\"b\\\\c\\n\"", CompileManifest.toJson(emptyList(), "a\"b\\c\n", 1).substringAfter("\"main\":").substringBefore(",\"maxPasses\""))
    }

    @Test fun graphicsPathsAreRelativeToTheMainFile() {
        assertEquals("images/a.png", GraphicsPath.relativeTo("main.tex", "images/a.png"))
        assertEquals("../images/a.png", GraphicsPath.relativeTo("thesis/main.tex", "images/a.png"))
        assertEquals("figs/a.png", GraphicsPath.relativeTo("thesis/main.tex", "thesis/figs/a.png"))
        assertEquals("\\includegraphics[width=0.8\\linewidth]{images/a.png}", GraphicsPath.includeCommand("main.tex", "images/a.png"))
    }

    @Test fun everyTemplateIsBundledAndComplete() {
        val assets = File("src/main/assets")
        LatexTemplate.entries.forEach { t ->
            t.assetPaths().forEach { (_, asset) -> assertTrue("${t.name}: $asset", File(assets, asset).isFile) }
            val main = File(assets, "templates/${t.dir}/main.tex").readText()
            assertTrue(t.name, main.contains("\\documentclass") && main.contains("\\begin{document}") && main.contains("\\end{document}"))
        }
        assertTrue(File(assets, "templates/paper/refs.bib").readText().contains("@book{lamport1994"))
    }

    @Test fun theMainFileIsTheWholeDocumentNotAFigureOrTest() {
        val doc = "\\documentclass{report}\n\\begin{document}\n\\tableofcontents\n\\include{chapters/one}\n\\end{document}\n"
        val p = store.create(
            "zip",
            mapOf(
                "a_figure.tex" to "\\documentclass{standalone}\n\\begin{document}x\\end{document}".toByteArray(),
                "check_test.tex" to "\\documentclass{article}\n\\begin{document}x\\end{document}".toByteArray(),
                "zz_report_g10.tex" to doc.toByteArray(),
                "chapters/one.tex" to "% \\documentclass{article}\nText".toByteArray(),
            ),
        )
        assertEquals("zz_report_g10.tex", p.mainFile)
    }

    @Test fun aBibliographyThatCameWithTheProjectIsCompiledAndKept() {
        val p = store.create("arxiv", mapOf("main.tex" to "x".toByteArray(), "main.bbl" to "\\bibitem{a}".toByteArray()))
        assertTrue(CompileManifest.entries(store.tree(p), p.mainFile).any { it.path == "main.bbl" })
        store.cleanBuildFiles(p)
        assertTrue(File(p.rootPath, "main.bbl").isFile)
    }
}
