package dev.markforge.feature.latex

import dev.markforge.core.model.Severity
import dev.markforge.feature.latex.log.TexLogParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every log here was produced by MarkForge's bundled pdfTeX (TeX Live 2023, BusyTeX WASM). */
class TexLogParserTest {
    private fun log(name: String) = javaClass.classLoader!!.getResource("logs/$name.log")!!.readText()
    private fun errors(name: String) = TexLogParser.parse(log(name)).filter { it.severity == Severity.ERROR }

    @Test fun undefinedControlSequence() {
        val e = errors("undefined_command").single()
        assertEquals("Undefined control sequence", e.message)
        assertEquals("main.tex", e.file)
        assertEquals(4, e.line)
        assertTrue(e.hint!!.startsWith("\\undefinedcommandxyz isn't defined"))
    }

    @Test fun missingPackageGetsLineFromEmergencyStop() {
        val e = errors("missing_package").single()
        assertEquals("File `doesnotexist.sty' not found", e.message)
        assertEquals(3, e.line)
        assertEquals("main.tex", e.file)
        assertTrue(e.hint!!.contains("isn't in the offline TeX bundle"))
    }

    @Test fun missingDollar() {
        val e = errors("missing_dollar").single()
        assertEquals(3, e.line)
        assertTrue(e.hint!!.contains("inside \$…\$"))
    }

    @Test fun fontNeedingMetafontGetsLmodernHint() {
        val e = errors("missing_font").single()
        assertNull(e.line)
        assertTrue(e.message.contains("tcrm1095"))
        assertTrue(e.hint!!.contains("lmodern"))
    }

    @Test fun unbalancedBraceInInputFile() {
        val e = errors("sections_error").single()
        assertTrue(e.message.startsWith("File ended while scanning use of \\frac"))
        assertEquals(3, e.line)
        assertTrue(e.hint!!.contains("{ has no matching }"))
    }

    @Test fun warningsAndBadBoxesWithLines() {
        val all = TexLogParser.parse(log("warnings"))
        assertTrue(all.none { it.severity == Severity.ERROR })
        val ref = all.first { it.message.startsWith("Reference") }
        assertEquals(4, ref.line)
        assertEquals(Severity.WARNING, ref.severity)
        assertNotNull(ref.hint)
        val cite = all.first { it.message.startsWith("Citation `ghost'") }
        assertEquals(4, cite.line)
        val box = all.first { it.severity == Severity.BADBOX }
        assertEquals(6, box.line)
        assertTrue(box.message.startsWith("Overfull \\hbox"))
        // "There were undefined references" is a summary, not a separate problem.
        assertTrue(all.none { it.message.startsWith("There were undefined") })
    }

    @Test fun packageWarningContinuationLinesAreJoined() {
        val text = """
            Package hyperref Warning: Token not allowed in a PDF string (Unicode):
            (hyperref)                removing `math shift' on input line 12.
        """.trimIndent()
        val w = TexLogParser.parse(text).single()
        assertEquals(12, w.line)
        assertEquals("hyperref: Token not allowed in a PDF string (Unicode): removing `math shift'", w.message)
    }

    @Test fun fileLineErrorsInSubfoldersKeepTheirPath() {
        val e = TexLogParser.parse("./sections/intro.tex:7: Missing } inserted.\nl.7 x").single()
        assertEquals("sections/intro.tex", e.file)
        assertEquals(7, e.line)
    }

    @Test fun cleanLogHasNoDiagnostics() {
        assertTrue(TexLogParser.parse("This is pdfTeX\nOutput written on main.pdf (1 page).").isEmpty())
    }
}
