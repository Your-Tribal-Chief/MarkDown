package dev.markforge.feature.latex

import dev.markforge.feature.latex.editor.EditState
import dev.markforge.feature.latex.editor.EditorAssist
import dev.markforge.feature.latex.editor.LatexHighlighter
import dev.markforge.feature.latex.editor.Snippets
import dev.markforge.feature.latex.editor.TokenKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorTest {
    /** Simulates typing [typed] at the caret position marked with | in [before]. */
    private fun type(before: String, typed: Char): EditState {
        val pos = before.indexOf('|')
        val text = before.replace("|", "")
        val b = EditState(text, pos)
        val a = EditState(text.substring(0, pos) + typed + text.substring(pos), pos + 1)
        return EditorAssist.afterInput(b, a)
    }
    private fun EditState.show() = text.substring(0, selStart) + "|" + text.substring(selStart)

    @Test fun bracesAndMathAreClosed() {
        assertEquals("\\textbf{|}", type("\\textbf|", '{').show())
        assertEquals("x[|]", type("x|", '[').show())
        assertEquals("a \$|\$", type("a |", '$').show())
    }

    @Test fun noAutoCloseBeforeWordsOrAfterBackslash() {
        assertEquals("{|word", type("|word", '{').show())
        assertEquals("\\{|", type("\\|", '{').show())
        assertEquals("x\$|", type("x|", '$').show())
    }

    @Test fun typingTheCloserSkipsOverIt() {
        assertEquals("\\frac{a}|", type("\\frac{a|}", '}').show())
        assertEquals("\$x\$|", type("\$x|\$", '$').show())
    }

    @Test fun beginGetsItsEnd() {
        val r = type("  \\begin{align}|", '\n')
        assertEquals("  \\begin{align}\n    |\n  \\end{align}", r.show())
        val opts = type("\\begin{figure}[h]|", '\n')
        assertEquals("\\begin{figure}[h]\n  |\n\\end{figure}", opts.show())
    }

    @Test fun beginAlreadyClosedIsNotDuplicated() {
        val r = type("\\begin{itemize}|\n\\end{itemize}", '\n')
        assertEquals("\\begin{itemize}\n|\n\\end{itemize}", r.show())
    }

    @Test fun newlineKeepsIndentation() {
        assertEquals("    \\item a\n    |", type("    \\item a|", '\n').show())
    }

    @Test fun multiCharacterEditsPassThrough() {
        val b = EditState("ab", 2)
        val a = EditState("ab{{", 4)
        assertEquals(a, EditorAssist.afterInput(b, a))
    }

    @Test fun snippetsPlaceCaretAndWrapSelection() {
        val frac = Snippets.all.first { it.label == "\\frac" }
        assertEquals("x = \\frac{|}{}", Snippets.apply(EditState("x = ", 4), frac).show())
        val bold = Snippets.all.first { it.label == "\\textbf" }
        val wrapped = Snippets.apply(EditState("make this bold", 5, 9), bold)
        assertEquals("make \\textbf{this|} bold", wrapped.show())
        val align = Snippets.all.first { it.label == "align" }
        assertEquals("\\begin{align}\n  |\n\\end{align}", Snippets.apply(EditState("", 0), align).show())
        assertEquals("ab\\includegraphics{x}|", Snippets.insert(EditState("ab", 2), "\\includegraphics{x}").show())
    }

    @Test fun lineOffsets() {
        val t = "a\nbb\nccc"
        assertEquals(0, EditorAssist.offsetOfLine(t, 1))
        assertEquals(2, EditorAssist.offsetOfLine(t, 2))
        assertEquals(5, EditorAssist.offsetOfLine(t, 3))
        assertEquals(t.length, EditorAssist.offsetOfLine(t, 99))
        assertEquals(3, EditorAssist.lineOf(t, 6))
    }

    @Test fun highlighterTokens() {
        val src = "\\section{Intro} % note\nCost \$x^2\$ and \\begin{align}"
        val tokens = LatexHighlighter.tokenize(src)
        fun at(s: String) = tokens.first { src.substring(it.start, it.end) == s }.kind
        assertEquals(TokenKind.COMMAND, at("\\section"))
        assertEquals(TokenKind.COMMENT, at("% note"))
        assertEquals(TokenKind.MATH, at("\$x^2\$"))
        assertEquals(TokenKind.ENVIRONMENT, at("align"))
        assertEquals(TokenKind.BRACE, at("{"))
    }

    @Test fun unclosedInlineMathStopsAtBlankLine() {
        val src = "price \$5\n\nnext paragraph"
        val math = LatexHighlighter.tokenize(src).filter { it.kind == TokenKind.MATH }
        assertTrue(math.all { it.end <= src.indexOf("\n\n") + 1 })
    }
}
