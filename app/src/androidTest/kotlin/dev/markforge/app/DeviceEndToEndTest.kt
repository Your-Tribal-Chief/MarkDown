package dev.markforge.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Runs the real app on a device/emulator: every tab opens, and a LaTeX project created from a
 * template compiles to a real PDF with the on-device engine (WebView + WebAssembly pdfTeX).
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class DeviceEndToEndTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    /** Like waitUntil, but on timeout reports what the app was showing and what the TeX engine said. */
    private fun waitOrExplain(timeoutMs: Long, condition: () -> Boolean) {
        try {
            compose.waitUntil(timeoutMs, condition)
        } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            val engine = org.koin.core.context.GlobalContext.get().get<dev.markforge.feature.latex.engine.TexEngine>()
            val screen = compose.onAllNodes(androidx.compose.ui.test.hasText("", substring = true), useUnmergedTree = true)
                .fetchSemanticsNodes().mapNotNull { n ->
                    n.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text) { null }?.joinToString(" ")
                }.distinct().take(40)
            throw AssertionError(
                "Timed out. Engine status=${engine.status.value}, progress=${engine.progress.value}\n" +
                    "Engine log:\n" + engine.recentLog().takeLast(40).joinToString("\n") +
                    "\nOn screen: " + screen.joinToString(" | "),
                e,
            )
        }
    }

    /** Creates a project from the default template; taps again if a busy emulator lost the first tap. */
    private fun newProject() {
        fun dialogOpen() = compose.onAllNodes(hasText("Create") and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
        for (attempt in 1..5) {
            if (dialogOpen()) break
            compose.onNodeWithText("New project").performClick()
            runCatching { compose.waitUntil(5_000) { dialogOpen() } }
        }
        compose.onNode(hasText("Create") and hasClickAction()).performClick()
    }

    private fun tab(label: String) = compose.onNode(hasText(label) and hasClickAction()).performClick()

    @Test fun everyTabOpensWithoutCrashing() {
        for (label in listOf("Paste", "LaTeX", "PDF", "Settings", "Library")) {
            tab(label)
            compose.waitForIdle()
        }
        compose.onNodeWithText("Open file").assertExists()
    }

    @Test fun latexProjectCompilesToARealPdfOnDevice() {
        tab("LaTeX")
        newProject()

        // The engine loads TeX Live into the WebView; Compile becomes clickable once it's ready.
        waitOrExplain(300_000) {
            compose.onAllNodes(hasText("Compile") and hasClickAction() and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(hasText("Compile") and hasClickAction() and isEnabled()).performClick()
        waitOrExplain(300_000) {
            compose.onAllNodes(hasText("PDF ready", substring = true)).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodes(hasText("error", substring = true) and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
        }

        // The compiled PDF must actually show in the preview pane.
        waitOrExplain(60_000) { compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Page 1")).fetchSemanticsNodes().isNotEmpty() }

        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val pdf = File(ctx.filesDir, "latex_projects").walkTopDown().firstOrNull { it.name == "main.pdf" }
        val log = File(ctx.filesDir, "latex_projects").walkTopDown().firstOrNull { it.name == "main.log" }?.readText().orEmpty()
        assertTrue("no PDF was produced. Log tail:\n" + log.takeLast(3000), pdf != null)
        assertEquals("%PDF-", pdf!!.readBytes().copyOfRange(0, 5).decodeToString())
        assertTrue("PDF too small: ${pdf.length()}", pdf.length() > 5_000)
    }

    /** The reported bug: a folder could be created, but nothing could be created or imported into it. */
    @Test fun filesCanBeCreatedInsideAFolder() {
        tab("LaTeX")
        newProject()
        waitOrExplain(60_000) { compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Project files")).fetchSemanticsNodes().isNotEmpty() }

        compose.onNode(androidx.compose.ui.test.hasContentDescription("Project files")).performClick()
        compose.onNode(hasText("New folder") and hasClickAction()).performClick()
        compose.onNode(hasText("Create") and hasClickAction()).performClick() // default name "sections"
        waitOrExplain(10_000) { compose.onAllNodes(hasText("Adding to: sections/")).fetchSemanticsNodes().isNotEmpty() }

        compose.onNode(androidx.compose.ui.test.hasContentDescription("Options for sections")).performClick()
        compose.onNode(hasText("New file here")).performClick()
        compose.onNode(hasText("Create") and hasClickAction()).performClick() // default name "chapter.tex"

        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        waitOrExplain(10_000) {
            File(ctx.filesDir, "latex_projects").walkTopDown().any { it.isFile && it.path.endsWith("/sections/chapter.tex") }
        }
        // The new file opens in the editor.
        waitOrExplain(10_000) { compose.onAllNodes(hasText("sections/chapter.tex", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }

    private val store get() = org.koin.core.context.GlobalContext.get().get<dev.markforge.feature.latex.project.LatexProjectStore>()

    private fun zipOf(vararg entries: Pair<String, String>): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(out).use { z ->
            entries.forEach { (name, text) ->
                z.putNextEntry(java.util.zip.ZipEntry(name))
                z.write(text.toByteArray())
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun openProjectAndCompile(name: String) {
        tab("LaTeX")
        waitOrExplain(20_000) { compose.onAllNodes(hasText(name)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText(name)).performClick()
        waitOrExplain(300_000) {
            compose.onAllNodes(hasText("Compile") and hasClickAction() and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(hasText("Compile") and hasClickAction() and isEnabled()).performClick()
    }

    /** An Overleaf-style .zip (with a sub-folder, a bibliography and a "../" entry) becomes a project that compiles. */
    @Test fun zipProjectImportsAndCompiles() {
        val zip = zipOf(
            "main.tex" to "\\documentclass{article}\n\\begin{document}\n\\input{sections/intro}\nSee \\cite{knuth}.\n" +
                "\\bibliographystyle{plain}\n\\bibliography{refs}\n\\end{document}\n",
            "sections/intro.tex" to "\\section{Intro}Imported from a zip.\n",
            "refs.bib" to "@book{knuth, author={Donald Knuth}, title={The TeXbook}, year={1984}, publisher={Addison-Wesley}}\n",
            "../outside.tex" to "must be skipped",
        )
        // On Android 14+ the platform rejects "../" names itself unless MarkForge's own check is used.
        dev.markforge.feature.latex.project.ZipSupport.useOwnPathChecks()
        val (project, stats) = store.importZipProject("Zipped", { java.io.ByteArrayInputStream(zip) })
        assertEquals(3, stats.files)
        assertTrue(stats.skipped.any { it.contains("unsafe") })
        assertEquals("main.tex", project.mainFile)

        openProjectAndCompile("Zipped")
        waitOrExplain(300_000) { compose.onAllNodes(hasText("PDF ready", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        val pdf = File(project.rootPath, "main.pdf")
        assertTrue(pdf.isFile && pdf.length() > 5_000)
        val log = File(project.rootPath, "main.log").readText()
        assertTrue("BibTeX didn't run:\n" + log.takeLast(2000), log.contains("bibtex8"))
    }

    /**
     * The reported problem: an ACM paper (acmart.cls isn't bundled) failed with "File `acmart.cls'
     * not found". The class, and the fonts it needs (Libertine, newtx, Inconsolata), are downloaded
     * from TeX Live during the compile, and the paper compiles.
     */
    @Test fun missingClassAndFontsAreDownloadedFromTexLive() {
        store.create(
            "ACM paper",
            mapOf(
                "main.tex" to (
                    "\\documentclass[sigconf]{acmart}\n\\begin{document}\n\\title{On-device test}\n" +
                        "\\author{Ada Lovelace}\n\\affiliation{\\institution{BUET}\\city{Dhaka}\\country{Bangladesh}}\n" +
                        "\\begin{abstract}A short abstract.\\end{abstract}\n\\maketitle\n\\section{Introduction}\n" +
                        "Text, \\texttt{code} and math \$x^2 + \\alpha\$.\n\\end{document}\n"
                    ).toByteArray(),
            ),
        )
        openProjectAndCompile("ACM paper")
        waitOrExplain(900_000) {
            compose.onAllNodes(hasText("PDF ready", substring = true)).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodes(hasText("error", substring = true) and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
        }
        val project = store.get("ACM paper")!!
        val log = File(project.rootPath, "main.log").takeIf { it.isFile }?.readText().orEmpty()
        val packages = org.koin.core.context.GlobalContext.get().get<dev.markforge.feature.latex.engine.TexPackages>()
        assertTrue("acmart wasn't downloaded: ${packages.installed()}\n" + log.takeLast(3000), "acmart" in packages.installed())
        assertTrue("no PDF; downloaded ${packages.installed()}. Log:\n" + log.takeLast(4000), File(project.rootPath, "main.pdf").isFile)
    }

    /** Stop ends a compile that would never finish, and the engine compiles again afterwards. */
    @Test fun stopInterruptsALongCompile() {
        store.create("Forever", mapOf("main.tex" to "\\documentclass{article}\n\\begin{document}\n\\loop\\iftrue\\repeat\n\\end{document}\n".toByteArray()))
        openProjectAndCompile("Forever")
        waitOrExplain(60_000) { compose.onAllNodes(hasText("Stop") and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        Thread.sleep(5_000)
        compose.onNode(hasText("Stop") and hasClickAction()).performClick()
        waitOrExplain(30_000) { compose.onAllNodes(hasText("Compile stopped", substring = true)).fetchSemanticsNodes().isNotEmpty() }

        // Fix the document and compile again with the restarted engine.
        val project = store.get("Forever")!!
        store.write(project, "main.tex", "\\documentclass{article}\n\\begin{document}\nFixed.\n\\end{document}\n")
        waitOrExplain(300_000) {
            compose.onAllNodes(hasText("Compile") and hasClickAction() and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(hasText("Compile") and hasClickAction() and isEnabled()).performClick()
        waitOrExplain(300_000) { compose.onAllNodes(hasText("PDF ready", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(File(project.rootPath, "main.pdf").length() > 1_000)
    }
}
