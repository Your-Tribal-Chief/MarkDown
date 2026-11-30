package dev.markforge.feature.markdown

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The reader must work with no network: every script, theme and font it references is in the APK. */
class BundledAssetsTest {
    private val root = File("src/main/assets/reader")

    private fun asset(path: String, minBytes: Long) {
        val f = File(root, path)
        assertTrue("$path missing", f.isFile)
        assertTrue("$path too small (${f.length()} bytes)", f.length() >= minBytes)
    }

    @Test fun librariesAreBundled() {
        asset("mathjax/tex-svg-full.js", 1_000_000)
        asset("lib/markdown-it.min.js", 50_000)
        asset("lib/markdown-it-footnote.min.js", 2_000)
        asset("lib/highlight.min.js", 50_000)
        asset("lib/mermaid.min.js", 1_000_000)
        asset("fonts/jetbrains_mono_regular.ttf", 100_000)
        asset("fonts/NotoSansBengali-Regular.ttf", 50_000)
    }

    @Test fun everyReferencedFileExists() {
        val html = File(root, "reader.html").readText()
        val js = File(root, "reader.js").readText()
        val css = File(root, "reader.css").readText()
        val refs = Regex("(?:src|href)=\"([^\"#:]+)\"").findAll(html).map { it.groupValues[1] } +
            Regex("loadScript\\('([^']+)'\\)").findAll(js).map { it.groupValues[1] } +
            Regex("url\\(\"([^\"]+)\"\\)").findAll(css).map { it.groupValues[1] }
        refs.forEach { assertTrue("referenced but not bundled: $it", File(root, it).isFile) }
        listOf("github", "github-dark", "nord", "base16/dracula", "base16/solarized-light").forEach {
            assertTrue(File(root, "hljs/$it.min.css").isFile)
        }
    }

    @Test fun noRemoteUrlsInTheReaderShell() {
        listOf("reader.html", "reader.js", "reader.css").forEach { name ->
            val text = File(root, name).readText()
            assertTrue("$name loads something remote", !Regex("(src|href)=\"https?://|loadScript\\('https?://").containsMatchIn(text))
        }
    }
}
