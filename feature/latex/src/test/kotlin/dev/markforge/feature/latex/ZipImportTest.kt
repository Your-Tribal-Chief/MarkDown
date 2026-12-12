package dev.markforge.feature.latex

import dev.markforge.feature.latex.project.CompileManifest
import dev.markforge.feature.latex.project.FolderImporter
import dev.markforge.feature.latex.project.LatexProjectStore
import dev.markforge.feature.latex.project.ZipImporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ZipImportTest {
    @get:Rule val tmp = TemporaryFolder()
    private val store by lazy { LatexProjectStore(File(tmp.root, "latex_projects")) }

    private fun zip(vararg entries: Pair<String, ByteArray?>, charset: Charset = Charsets.UTF_8): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes, charset).use { z ->
            entries.forEach { (name, data) ->
                z.putNextEntry(ZipEntry(name))
                data?.let(z::write)
                z.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    private fun opener(bytes: ByteArray): () -> java.io.InputStream = { ByteArrayInputStream(bytes) }

    /** What Overleaf's "Download Source" gives: the project files at the top of the zip. */
    private fun overleafZip() = zip(
        "main.tex" to "\\documentclass{article}\\begin{document}\\input{sections/intro}\\cite{a}\\end{document}".toByteArray(),
        "refs.bib" to "@misc{a, title={A}}".toByteArray(),
        "sections/" to null,
        "sections/intro.tex" to "Intro".toByteArray(),
        "figures/plot.png" to ByteArray(20) { it.toByte() },
        "__MACOSX/._main.tex" to "junk".toByteArray(),
        ".DS_Store" to "junk".toByteArray(),
        "sections/.hidden.tex" to "junk".toByteArray(),
    )

    @Test fun overleafZipBecomesAProject() {
        val (project, stats) = store.importZipProject("Thesis", opener(overleafZip()))
        assertEquals("Thesis", project.name)
        assertEquals("main.tex", project.mainFile)
        assertEquals(4, stats.files)
        val tree = store.tree(project).map { it.relativePath }
        assertEquals(listOf("figures", "figures/plot.png", "sections", "sections/intro.tex", "main.tex", "refs.bib"), tree)
        assertEquals(20L, File(project.rootPath, "figures/plot.png").length())
        assertTrue(stats.skipped.any { it.startsWith("__MACOSX/") })
        val manifest = CompileManifest.entries(store.tree(project), project.mainFile).map { it.path }
        assertTrue("sections/intro.tex" in manifest && "figures/plot.png" in manifest)
        // No staging folders are left behind, and the same zip again is a second project.
        assertEquals(listOf("Thesis"), store.list().map { it.name })
        assertEquals("Thesis (2)", store.importZipProject("Thesis", opener(overleafZip())).first.name)
    }

    @Test fun zipOfAFolderGivesTheFolderContents() {
        val bytes = zip(
            "paper-main/" to null,
            "paper-main/paper.tex" to "\\documentclass{article}".toByteArray(),
            "paper-main/img/a.jpg" to ByteArray(3),
        )
        val (project, _) = store.importZipProject(ZipImporter.projectNameFor("paper-main.zip"), opener(bytes))
        assertEquals("paper-main", project.name)
        assertEquals("paper.tex", project.mainFile)
        assertTrue(File(project.rootPath, "img/a.jpg").isFile)
        assertFalse(File(project.rootPath, "paper-main").exists())
    }

    @Test fun zipSlipAndBadZipsAreRejectedSafely() {
        val evil = zip(
            "../evil.tex" to "x".toByteArray(),
            "ok/../../evil2.tex" to "x".toByteArray(),
            "/abs.tex" to "x".toByteArray(),
            "good.tex" to "\\documentclass{article}".toByteArray(),
        )
        val (project, stats) = store.importZipProject("evil", opener(evil))
        assertEquals(1, stats.files)
        assertEquals(3, stats.skipped.count { it.endsWith("(unsafe path)") })
        assertFalse(File(tmp.root, "evil.tex").exists() || File(tmp.root, "latex_projects/evil.tex").exists() || File(tmp.root, "evil2.tex").exists())
        assertEquals("good.tex", project.mainFile)

        assertThrows(IOException::class.java) { store.importZipProject("notzip", opener("hello, not a zip".toByteArray())) }
        assertThrows(IOException::class.java) { store.importZipProject("empty", opener(zip(".git/config" to "x".toByteArray()))) }
        assertEquals(listOf("evil"), store.list().map { it.name })
        assertTrue(File(tmp.root, "latex_projects").listFiles()!!.none { it.name.startsWith(".import") })
    }

    @Test fun legacyCodePageNamesAreRead() {
        // A name with bytes that aren't valid UTF-8 (written by an old Windows zip tool).
        val bytes = zip("café.tex" to "\\documentclass{article}".toByteArray(), charset = Charset.forName("IBM437"))
        val (project, stats) = store.importZipProject("legacy", opener(bytes))
        assertEquals(1, stats.files)
        assertEquals("café.tex", project.mainFile)
    }

    @Test fun zipIntoAProjectFolderKeepsExistingFiles() {
        val project = store.create("p", mapOf("main.tex" to "mine".toByteArray()))
        store.createFolder(project, "chapters")
        val bytes = zip("main.tex" to "theirs".toByteArray(), "ch1.tex" to "one".toByteArray(), "figs/f.png" to ByteArray(2))
        val stats = store.importZipInto(project, "chapters", opener(bytes))
        assertEquals(3, stats.files)
        assertTrue(File(project.rootPath, "chapters/figs/f.png").isFile)
        val again = store.importZipInto(project, "", opener(bytes))
        assertEquals("mine", File(project.rootPath, "main.tex").readText())
        assertTrue(again.skipped.any { it.startsWith("main.tex") })
    }

    @Test fun oversizedEntriesAreSkippedByTheirRealSize() {
        val big = ByteArray((FolderImporter.MAX_FILE_BYTES + 1).toInt())
        val bytes = zip("main.tex" to "\\documentclass{article}".toByteArray(), "huge.bin" to big)
        val (project, stats) = store.importZipProject("big", opener(bytes))
        assertEquals(1, stats.files)
        assertTrue(stats.skipped.single().startsWith("huge.bin"))
        assertFalse(File(project.rootPath, "huge.bin").exists())
        assertTrue(File(project.rootPath).walkTopDown().none { it.name.endsWith(".part") })
    }

    @Test fun treeListsFolderContentsUnderTheirFolder() {
        val project = store.create("t", mapOf("main.tex" to "x".toByteArray(), "zeta.tex" to ByteArray(0), "a/b/deep.tex" to ByteArray(0), "a/one.tex" to ByteArray(0)))
        assertEquals(
            listOf("a", "a/b", "a/b/deep.tex", "a/one.tex", "images", "main.tex", "zeta.tex"),
            store.tree(project).map { it.relativePath },
        )
    }

    @Test fun newFileWithoutExtensionIsTex() {
        val project = store.create("n", mapOf("main.tex" to "x".toByteArray()))
        store.createFolder(project, "sections")
        assertEquals("sections/intro.tex", store.createFile(project, "sections/intro"))
        assertEquals("sections/refs.bib", store.createFile(project, "sections/refs.bib"))
    }
}
