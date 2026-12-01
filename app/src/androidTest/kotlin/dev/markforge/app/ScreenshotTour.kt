package dev.markforge.app

import android.graphics.Bitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.hasContentDescription
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.services.storage.TestStorage
import dev.markforge.core.data.repo.SettingsRepository
import dev.markforge.core.model.DarkModePreference
import dev.markforge.feature.markdown.paste.PasteAction
import dev.markforge.feature.markdown.paste.PasteSession
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext

/**
 * Walks the real app on the emulator and saves screenshots (attached to each CI release), so the
 * Liquid Glass look and the reader's math rendering can be checked on an actual Android renderer.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ScreenshotTour {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String, settleMs: Long = 1200) {
        compose.waitForIdle()
        Thread.sleep(settleMs)
        val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        TestStorage().openOutputFile("screens/$name.png").use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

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

    private fun back() = compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

    @Test fun tour() {
        shot("01_library_light")

        tab("Paste")
        val session = GlobalContext.get().get<PasteSession>()
        compose.runOnUiThread { session.dispatch(PasteAction.TextChanged(SAMPLE)) }
        shot("02_quick_paste")
        compose.onNode(hasText("Preview") and hasClickAction()).performClick()
        waitOrExplain(30_000) { compose.onAllNodes(hasText("Temporary, not saved")).fetchSemanticsNodes().isNotEmpty() }
        shot("03_reader_bare_math", settleMs = 9000) // WebView + MathJax
        compose.onNode(androidx.compose.ui.test.hasContentDescription("Contents") and hasClickAction()).performClick()
        shot("03b_reader_contents", settleMs = 1500)
        back()
        back()

        tab("PDF")
        shot("04_pdf_tab")
        tab("Settings")
        shot("05_settings_glass")

        tab("LaTeX")
        compose.onNodeWithText("New project").performClick()
        compose.onNodeWithText("Create").performClick()
        waitOrExplain(300_000) { compose.onAllNodes(hasText("Compile") and hasClickAction() and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        shot("06_latex_editor")
        compose.onNode(hasText("Compile") and hasClickAction() and isEnabled()).performClick()
        waitOrExplain(300_000) { compose.onAllNodes(hasText("PDF ready", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        waitOrExplain(60_000) { compose.onAllNodes(hasContentDescription("Page 1")).fetchSemanticsNodes().isNotEmpty() }
        shot("07_latex_compiled_pdf", settleMs = 2500)
        back()

        val settings = GlobalContext.get().get<SettingsRepository>()
        runBlocking { settings.updateGlassConfig { it.copy(darkMode = DarkModePreference.DARK) } }
        tab("Library")
        shot("08_library_dark", settleMs = 2000)
        tab("Paste")
        compose.onNode(hasText("Preview") and hasClickAction()).performClick()
        shot("09_reader_dark", settleMs = 9000)
    }

    private companion object {
        /** Shaped like the user's paste: math without $ delimiters, a table right after a list. */
        val SAMPLE = """
            # তোমার দেওয়া সব ফাইল: Graph Theory

            * CO4 (Real-World Modeling): বাস্তব সমস্যাকে গ্রাফে রূপান্তর করে সমাধান করা।
            | নোটস ফাইল | কভার করা অধ্যায় ও মূল টপিক |
            |---|---|
            | 2_(ch3.1).pdf | Connected components (n-m \le c \le \dots), Edge bounds (n-k \le m \le \frac{(n-k)(n-k+1)}{2}) |

            * Chapter 3:
                * Connectivity (\kappa, \kappa', \delta): Whitney's inequality \kappa(G) \le \kappa'(G) \le \delta(G) এর প্রমাণ; k-connected গ্রাফে m \ge \lceil \frac{kn}{2} \rceil প্রমাণ।
                * Harary graph H_{k,n} আঁকা; Cayley's formula (n^{n-2}).

            > [!TIP]
            > Delimited math still works: ${'$'}e^{i\pi} + 1 = 0${'$'} and
            ${'$'}${'$'}\sum_{k=1}^{n} k = \frac{n(n+1)}{2}${'$'}${'$'}

            ```python
            print("cost: $5")
            ```
        """.trimIndent()
    }
}
