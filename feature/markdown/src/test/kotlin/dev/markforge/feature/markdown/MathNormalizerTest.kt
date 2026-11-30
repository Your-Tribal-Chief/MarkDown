package dev.markforge.feature.markdown

import dev.markforge.feature.markdown.render.MathNormalizer
import dev.markforge.feature.markdown.render.MathNormalizer.placeholder
import dev.markforge.feature.markdown.render.MathSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MathNormalizerTest {
    private fun n(s: String) = MathNormalizer.normalize(s)
    private val p0 = placeholder(0)
    private val p1 = placeholder(1)

    @Test fun allFourDelimiterStyles() {
        val r = n("a \$x\$ b \$\$y\$\$ c \\(z\\) d \\[w\\]")
        assertEquals("a $p0 b $p1 c ${placeholder(2)} d ${placeholder(3)}", r.markdown)
        assertEquals(
            listOf(MathSegment("x", false), MathSegment("y", true), MathSegment("z", false), MathSegment("w", true)),
            r.math,
        )
    }

    @Test fun chatGptMultilineDisplayKeepsLineBreaks() {
        val src = "Solve:\n\\[\n\\begin{aligned}\na &= b \\\\\nc &= d\n\\end{aligned}\n\\]\nDone."
        val r = n(src)
        assertEquals("Solve:\n$p0\nDone.", r.markdown)
        assertEquals("\n\\begin{aligned}\na &= b \\\\\nc &= d\n\\end{aligned}\n", r.math[0].tex)
        assertTrue(r.math[0].display)
    }

    @Test fun displayDollarsAcrossBlankLine() {
        val r = n("\$\$\na\n\nb\n\$\$")
        assertEquals(p0, r.markdown)
        assertEquals("\na\n\nb\n", r.math[0].tex)
    }

    @Test fun bareAlignEnvironmentAtLineStart() {
        val r = n("Text\n\\begin{align}\nx &= 1 \\\\\ny &= 2\n\\end{align}\nMore")
        assertEquals("Text\n$p0\nMore", r.markdown)
        assertTrue(r.math[0].tex.startsWith("\\begin{align}") && r.math[0].tex.endsWith("\\end{align}"))
        assertTrue(r.math[0].display)
    }

    @Test fun nonMathEnvironmentIsLeftAlone() {
        val src = "\\begin{itemize}\n\\item a\n\\end{itemize}"
        assertEquals(src, n(src).markdown)
        assertTrue(n(src).math.isEmpty())
    }

    @Test fun fencedCodeIsNeverTouched() {
        val src = "```bash\necho \"\$HOME costs \$5\"\nx=\$((1+2))\n```\nand \$a\$"
        val r = n(src)
        assertEquals("```bash\necho \"\$HOME costs \$5\"\nx=\$((1+2))\n```\nand $p0", r.markdown)
        assertEquals(1, r.math.size)
    }

    @Test fun tildeFenceAndLongerBacktickFence() {
        val src = "~~~\n\$x\$\n~~~\n````md\n```\n\$y\$\n```\n````\n\$z\$"
        val r = n(src)
        assertEquals(listOf("z"), r.math.map { it.tex })
        assertTrue(r.markdown.contains("\$x\$") && r.markdown.contains("\$y\$"))
    }

    @Test fun indentedFenceInListAndBlockquote() {
        val src = "1. Step\n    ```python\n    cost = '\$5'\n    ```\n> ```\n> \$q\$\n> ```"
        val r = n(src)
        assertTrue(r.math.isEmpty())
        assertEquals(src, r.markdown)
    }

    @Test fun inlineCodeSpansAreProtected() {
        val r = n("Use `\$x\$` or ``a `\$b\$` c`` but \$d\$")
        assertEquals("Use `\$x\$` or ``a `\$b\$` c`` but $p0", r.markdown)
        assertEquals("d", r.math.single().tex)
    }

    @Test fun pricesAreNotMath() {
        val src = "It costs \$5 and \$10, or \$ 20 \$ total."
        assertEquals(src, n(src).markdown)
        assertTrue(n(src).math.isEmpty())
    }

    @Test fun closingDollarFollowedByDigitIsNotAClose() {
        val src = "between \$3 and 4\$5"
        assertTrue(n(src).math.isEmpty())
    }

    @Test fun escapedDollarStaysLiteral() {
        val r = n("Price \\\$5 and \\\$6, math \$k\$")
        assertEquals("Price \\\$5 and \\\$6, math $p0", r.markdown)
        assertEquals("k", r.math.single().tex)
    }

    @Test fun mathCannotSpanBlankLine() {
        val src = "\$a\n\nb\$"
        assertTrue(n(src).math.isEmpty())
        val src2 = "\\(a\n\nb\\)"
        assertTrue(n(src2).math.isEmpty())
    }

    @Test fun unterminatedDelimitersStayLiteral() {
        val src = "Open \\[ never closed and \$\$ too"
        assertEquals(src, n(src).markdown)
    }

    @Test fun markdownSensitiveCharactersAreHidden() {
        val r = n("| a | \$|x|_1\$ |\n|---|---|\n| \$a_b * c_d\$ | 2 |")
        assertFalse(r.markdown.contains("_"))
        assertEquals(2, r.markdown.lines()[0].count { it == '|' } - 1)
        assertEquals("|x|_1", r.math[0].tex)
    }

    @Test fun doubleBackslashIsNotADelimiter() {
        val r = n("a \\\\[not math] b")
        assertTrue(r.math.isEmpty())
        assertEquals("a \\\\[not math] b", r.markdown)
    }

    @Test fun banglaAroundMathAndCrlfAndPlaceholderSpoofing() {
        val r = n("ক্ষেত্রফল \$\\pi r^2\$ হয়\r\nশেষ\uE0009\uE001")
        assertEquals("ক্ষেত্রফল $p0 হয়\nশেষ9", r.markdown)
        assertEquals(1, r.math.size)
    }

    @Test fun trailingNewlinePreserved() {
        assertEquals("x\n", n("x\n").markdown)
        assertEquals("x", n("x").markdown)
        assertEquals("", n("").markdown)
    }
}
