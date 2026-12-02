package dev.markforge.feature.latex

import dev.markforge.feature.latex.project.CompileManifest
import dev.markforge.feature.latex.project.FileImportNode
import dev.markforge.feature.latex.project.FolderImporter
import dev.markforge.feature.latex.project.LatexProjectStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class FolderImportTest {
    @get:Rule val tmp = TemporaryFolder()
    private val store by lazy { LatexProjectStore(File(tmp.root, "latex_projects")) }

    /** An Overleaf-style project as it might sit in Downloads. */
    private fun overleafFolder(): File {
        val src = tmp.newFolder("My Thesis")
        File(src, "main.tex").writeText("\\documentclass{report}\\begin{document}\\input{chapters/intro}\\end{document}")
        File(src, "refs.bib").writeText("@misc{a, title={A}}")
        File(src, "chapters").mkdirs()
        File(src, "chapters/intro.tex").writeText("Intro")
        File(src, "figures/plots").mkdirs()
        File(src, "figures/plots/a.png").writeBytes(ByteArray(10) { it.toByte() })
        File(src, ".git/objects").mkdirs()
        File(src, ".git/objects/x").writeText("git internals")
        File(src, ".DS_Store").writeText("x")
        File(src, "__MACOSX").mkdirs()
        File(src, "__MACOSX/._main.tex").writeText("x")
        return src
    }

    @Test fun importsAFolderAsAProjectWithItsStructure() {
        val (project, stats) = store.importProject("My Thesis", FileImportNode(overleafFolder()))
        assertEquals("My Thesis", project.name)
        assertEquals("main.tex", project.mainFile)
        assertEquals(4, stats.files)
        assertTrue(stats.skipped.any { it.startsWith(".git/") } && stats.skipped.any { it.startsWith("__MACOSX/") })
        val tree = store.tree(project).map { it.relativePath }
        assertTrue(tree.containsAll(listOf("main.tex", "refs.bib", "chapters", "chapters/intro.tex", "figures/plots/a.png")))
        assertFalse(tree.any { it.startsWith(".git") || it == ".DS_Store" || it.startsWith("__MACOSX") })
        assertEquals(10L, File(project.rootPath, "figures/plots/a.png").length())
        // Everything except build output goes to the compiler, keeping the folders.
        val manifest = CompileManifest.entries(store.tree(project), project.mainFile).map { it.path }
        assertTrue("chapters/intro.tex" in manifest && "figures/plots/a.png" in manifest)
        // Importing the same folder again makes a second project instead of overwriting.
        assertEquals("My Thesis (2)", store.importProject("My Thesis", FileImportNode(overleafFolder2())).first.name)
    }

    private fun overleafFolder2(): File = tmp.newFolder("again").also { File(it, "a.tex").writeText("\\documentclass{article}") }

    @Test fun mainFileInASubfolderIsFound() {
        val src = tmp.newFolder("nested")
        File(src, "notes/readme.tex").apply { parentFile.mkdirs() }.writeText("plain")
        File(src, "paper/paper.tex").apply { parentFile.mkdirs() }.writeText("\\documentclass{article}")
        assertEquals("paper/paper.tex", store.importProject("nested", FileImportNode(src)).first.mainFile)
    }

    @Test fun emptyOrNonFolderSourcesAreRejectedAndLeaveNothingBehind() {
        val empty = tmp.newFolder("empty")
        assertThrows(IOException::class.java) { store.importProject("empty", FileImportNode(empty)) }
        assertTrue(store.list().isEmpty())
        val file = tmp.newFile("x.tex")
        assertThrows(IllegalArgumentException::class.java) { store.importProject("x", FileImportNode(file)) }
    }

    @Test fun importFolderIntoAProjectFolder() {
        val project = store.create("p", mapOf("main.tex" to "x".toByteArray()))
        store.createFolder(project, "sections")
        val src = tmp.newFolder("chapter2")
        File(src, "part.tex").writeText("y")
        File(src, "img").mkdirs()
        File(src, "img/fig.jpg").writeBytes(ByteArray(3))
        val (rel, stats) = store.importFolder(project, "sections", FileImportNode(src))
        assertEquals("sections/chapter2", rel)
        assertEquals(2, stats.files)
        assertTrue(File(project.rootPath, "sections/chapter2/img/fig.jpg").isFile)
        // Same name again: a sibling, not a merge.
        assertEquals("sections/chapter2 (2)", store.importFolder(project, "sections", FileImportNode(src)).first)
        // Into the root.
        assertEquals("chapter2", store.importFolder(project, "", FileImportNode(src)).first)
    }

    @Test fun filesCanBeCreatedAndImportedInsideFolders() {
        val project = store.create("p", mapOf("main.tex" to "x".toByteArray()))
        store.createFolder(project, "sections")
        assertEquals("sections/intro.tex", store.createFile(project, "sections/intro.tex", "Intro"))
        assertEquals("sections/deep/more.tex", store.createFile(project, "sections/deep/more.tex"))
        assertEquals("sections/notes.sty", store.importFile(project, "sections", "notes.sty", "%".toByteArray()))
        assertEquals("sections/notes (2).sty", store.importFile(project, "sections", "notes.sty", "%".toByteArray()))
        assertEquals("brand-new/x.png", store.importFile(project, "brand-new", "x.png", ByteArray(1)))
        assertEquals("root.bib", store.importFile(project, "", "root.bib", ByteArray(0)))
        assertThrows(IOException::class.java) { store.importFile(project, "../escape", "x.tex", ByteArray(0)) }
    }

    @Test fun sizeLimitsSkipInsteadOfFailing() {
        val src = tmp.newFolder("big")
        File(src, "small.tex").writeText("ok")
        val big = File(src, "huge.bin")
        java.io.RandomAccessFile(big, "rw").use { it.setLength(FolderImporter.MAX_FILE_BYTES + 1) }
        val (project, stats) = store.importProject("big", FileImportNode(src))
        assertEquals(1, stats.files)
        assertTrue(stats.skipped.single().startsWith("huge.bin"))
        assertFalse(File(project.rootPath, "huge.bin").exists())
        assertTrue(stats.summary().contains("1 skipped"))
    }
}
