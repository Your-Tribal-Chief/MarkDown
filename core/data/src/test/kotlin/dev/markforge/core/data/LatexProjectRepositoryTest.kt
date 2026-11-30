package dev.markforge.core.data

import dev.markforge.core.data.latex.LatexProjectRepository
import dev.markforge.core.data.latex.LatexTemplate
import dev.markforge.core.model.LatexFileKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class LatexProjectRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun repo() = LatexProjectRepository(File(tmp.root, "latex_projects"))

    @Test fun createsProjectWithMainTexAndImagesFolder() {
        val r = repo()
        val p = r.create("Thesis", LatexTemplate.ACADEMIC_PAPER)
        val dir = r.projectDir(p.name)
        assertTrue(File(dir, "main.tex").readText().contains("\\documentclass[10pt,twocolumn]{article}"))
        assertTrue(File(dir, "images").isDirectory)
        assertEquals(listOf("Thesis"), r.list().map { it.name })
    }

    @Test fun everyTemplateIsACompleteDocument() {
        LatexTemplate.entries.forEach { t ->
            val tex = t.mainTex("Demo")
            assertTrue(t.name, tex.startsWith("\\documentclass"))
            assertTrue(t.name, tex.contains("\\begin{document}"))
            assertTrue(t.name, tex.trimEnd().endsWith("\\end{document}"))
            assertEquals(t.name, tex.split("\\begin{").size, tex.split("\\end{").size)
        }
    }

    @Test fun duplicateNamesGetASuffix() {
        val r = repo()
        r.create("Notes")
        assertEquals("Notes (2)", r.create("Notes").name)
    }

    @Test fun hostileNamesStayInsideRoot() {
        val r = repo()
        val p = r.create("../../evil")
        val dir = r.projectDir(p.name)
        assertTrue(dir.canonicalPath.startsWith(File(tmp.root, "latex_projects").canonicalPath))
        assertFalse(File(tmp.root, "evil").exists())
    }

    @Test fun fileCrudInsideProject() {
        val r = repo()
        val p = r.create("P").name
        r.createFile(p, "sections/intro.tex", "\\section{Intro}")
        r.createFile(p, "refs.bib", "@book{a, title={A}}")
        assertEquals("\\section{Intro}", r.readFile(p, "sections/intro.tex"))

        r.writeFile(p, "sections/intro.tex", "changed")
        assertEquals("changed", r.readFile(p, "sections/intro.tex"))

        r.renameFile(p, "sections/intro.tex", "sections/introduction.tex")
        val kinds = r.files(p).associate { it.relativePath to it.kind }
        assertEquals(LatexFileKind.TEX, kinds["sections/introduction.tex"])
        assertEquals(LatexFileKind.BIB, kinds["refs.bib"])
        assertEquals(LatexFileKind.FOLDER, kinds["sections"])

        assertTrue(r.deleteFile(p, "refs.bib"))
        assertFalse(r.files(p).any { it.relativePath == "refs.bib" })
    }

    @Test fun traversalInFilePathsIsRejected() {
        val r = repo()
        val p = r.create("P").name
        try {
            r.writeFile(p, "../other/main.tex", "x")
            fail("expected IOException")
        } catch (expected: IOException) { }
    }

    @Test fun creatingExistingFileFails() {
        val r = repo()
        val p = r.create("P").name
        try {
            r.createFile(p, "main.tex")
            fail("expected IOException")
        } catch (expected: IOException) { }
    }

    @Test fun imageImportCopiesBytesAndAvoidsCollisions() {
        val r = repo()
        val p = r.create("P").name
        val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())
        val first = r.importImage(p, "My Figure.PNG", png.inputStream())
        val second = r.importImage(p, "My Figure.PNG", png.inputStream())
        assertEquals("images/My_Figure.png", first)
        assertEquals("images/My_Figure_2.png", second)
        assertTrue(r.resolve(p, first).readBytes().contentEquals(png))
        assertTrue(LatexProjectRepository.includeGraphics(first).contains("\\includegraphics[width=0.8\\linewidth]{images/My_Figure.png}"))
    }

    @Test fun nonImageImportIsRejected() {
        val r = repo()
        val p = r.create("P").name
        try {
            r.importImage(p, "virus.exe", ByteArray(1).inputStream())
            fail("expected IOException")
        } catch (expected: IOException) { }
    }

    @Test fun renameAndDeleteProject() {
        val r = repo()
        r.create("Old")
        assertEquals("New", r.rename("Old", "New").name)
        assertTrue(r.delete("New"))
        assertTrue(r.list().isEmpty())
    }
}
