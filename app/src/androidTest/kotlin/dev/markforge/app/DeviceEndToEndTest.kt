package dev.markforge.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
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
        compose.waitUntil(timeoutMillis = 300_000) {
            compose.onAllNodes(hasText("Compile") and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(hasText("Compile") and hasClickAction()).performClick()
        compose.waitUntil(timeoutMillis = 300_000) {
            compose.onAllNodes(hasText("PDF ready", substring = true)).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodes(hasText("error", substring = true) and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
        }

        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val pdf = File(ctx.filesDir, "latex_projects").walkTopDown().firstOrNull { it.name == "main.pdf" }
        val log = File(ctx.filesDir, "latex_projects").walkTopDown().firstOrNull { it.name == "main.log" }?.readText().orEmpty()
        assertTrue("no PDF was produced. Log tail:\n" + log.takeLast(3000), pdf != null)
        assertEquals("%PDF-", pdf!!.readBytes().copyOfRange(0, 5).decodeToString())
        assertTrue("PDF too small: ${pdf.length()}", pdf.length() > 5_000)
    }
}
