package dev.markforge.feature.latex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Real on-device-engine smoke test: runs the exact assets that ship in the APK (BusyTeX pdfTeX
 * WASM + TeX Live data + PGF bundle + MarkForge driver) in headless Chrome, compiling test
 * documents and checking the output is a real PDF. Enabled in CI with MF_TEX_SMOKE=1
 * (needs Node and Chrome); skipped elsewhere.
 */
class RealCompileSmokeTest {
    @Test fun texSourceCompilesToARealPdf() {
        assumeTrue("set MF_TEX_SMOKE=1 to run", System.getenv("MF_TEX_SMOKE") == "1")
        val root = File(System.getProperty("markforge.root"))
        val bundle = File(System.getProperty("markforge.texbundle"))
        val script = File(root, "tools/texsmoke/smoke.mjs")
        assertTrue("engine not downloaded: $bundle", File(bundle, "busytex.wasm").isFile || File(bundle, "busytex.wasm.br").isFile)
        val process = ProcessBuilder("node", script.absolutePath, bundle.absolutePath, File(root, "feature/latex/src/main/assets/tex").absolutePath)
            .directory(script.parentFile)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().readText()
        assertTrue("smoke test timed out", process.waitFor(15, TimeUnit.MINUTES))
        println(output)
        assertEquals("smoke test failed:\n$output", 0, process.exitValue())
        assertTrue(output.contains("\"head\":\"%PDF-\""))
    }
}
