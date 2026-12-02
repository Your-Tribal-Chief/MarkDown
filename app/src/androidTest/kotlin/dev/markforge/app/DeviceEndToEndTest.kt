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
        compose.onNodeWithText("New project").performClick()
        compose.onNodeWithText("Create").performClick()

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
        compose.onNodeWithText("New project").performClick()
        compose.onNodeWithText("Create").performClick()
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
}
