package dev.markforge.feature.latex.editor

/** Editor text plus selection, without Compose types so it can be unit tested. */
data class EditState(val text: String, val selStart: Int, val selEnd: Int = selStart) {
    val hasSelection: Boolean get() = selStart != selEnd
}

/**
 * Typing helpers for LaTeX: closes brackets and inline math, skips over a closer you type
 * anyway, keeps indentation on Enter, and completes \begin{env} with its \end{env}.
 */
object EditorAssist {
    private val pairs = mapOf('{' to '}', '[' to ']', '(' to ')', '$' to '$')
    private val beginAtLineEnd = Regex("\\\\begin\\{([A-Za-z*]+)\\}(?:\\[[^\\]]*\\]|\\{[^}]*\\})*\\s*$")

    fun afterInput(before: EditState, after: EditState): EditState {
        val pos = before.selStart
        val typedOne = !before.hasSelection && !after.hasSelection &&
            after.text.length == before.text.length + 1 && after.selStart == pos + 1 &&
            after.text.regionMatches(0, before.text, 0, pos) &&
            after.text.regionMatches(pos + 1, before.text, pos, before.text.length - pos)
        if (!typedOne) return after
        val ch = after.text[pos]
        val next = before.text.getOrNull(pos)
        val prev = before.text.getOrNull(pos - 1)

        // Typing a closer that is already there just moves past it.
        if (ch in pairs.values && next == ch && prev != '\\') {
            return EditState(before.text, pos + 1)
        }
        if (ch == '\n') return newline(before, after, pos)

        val closer = pairs[ch] ?: return after
        if (prev == '\\') return after // \{ \[ \( \$ are literal / delimiters the user types fully
        if (next != null && (next.isLetterOrDigit() || next == '\\')) return after
        if (ch == '$' && prev != null && (prev.isLetterOrDigit())) return after
        return EditState(after.text.substring(0, pos + 1) + closer + after.text.substring(pos + 1), pos + 1)
    }

    private fun newline(before: EditState, after: EditState, pos: Int): EditState {
        val lineStart = before.text.lastIndexOf('\n', pos - 1) + 1
        val currentLine = before.text.substring(lineStart, pos)
        val indent = currentLine.takeWhile { it == ' ' || it == '\t' }
        val env = beginAtLineEnd.find(currentLine)?.groupValues?.get(1)
        val rest = before.text.substring(pos)
        if (env != null && !alreadyClosed(rest, env)) {
            val insert = "\n$indent  \n$indent\\end{$env}"
            val text = before.text.substring(0, pos) + insert + rest
            return EditState(text, pos + 1 + indent.length + 2)
        }
        if (indent.isEmpty()) return after
        val text = before.text.substring(0, pos) + "\n" + indent + rest
        return EditState(text, pos + 1 + indent.length)
    }

    /** True if the next \begin/\end of this env after the cursor is an \end (already balanced). */
    private fun alreadyClosed(rest: String, env: String): Boolean {
        val begin = rest.indexOf("\\begin{$env}")
        val end = rest.indexOf("\\end{$env}")
        return end >= 0 && (begin < 0 || end < begin)
    }

    /** Moves the cursor to the start of 1-based [line] (clamped). */
    fun offsetOfLine(text: String, line: Int): Int {
        if (line <= 1) return 0
        var current = 1
        for (i in text.indices) {
            if (text[i] == '\n') {
                current++
                if (current == line) return i + 1
            }
        }
        return text.length
    }

    fun lineOf(text: String, offset: Int): Int = text.substring(0, offset.coerceIn(0, text.length)).count { it == '\n' } + 1
}

/** A snippet: [CURSOR] marks where the caret lands, [SELECTION] where selected text goes. */
data class Snippet(val label: String, val template: String) {
    companion object {
        const val CURSOR = "\u2038"
        const val SELECTION = "\u2039SEL\u203A"
    }
}

object Snippets {
    private const val C = Snippet.CURSOR
    private const val S = Snippet.SELECTION

    val all: List<Snippet> = listOf(
        Snippet("\\frac", "\\frac{$S$C}{}"),
        Snippet("\\sum", "\\sum_{$C}^{}"),
        Snippet("\\int", "\\int_{$C}^{}"),
        Snippet("\$ \$", "\$$S$C\$"),
        Snippet("\$\$ \$\$", "\$\$$S$C\$\$"),
        Snippet("align", "\\begin{align}\n  $S$C\n\\end{align}"),
        Snippet("\\section", "\\section{$S$C}"),
        Snippet("\\textbf", "\\textbf{$S$C}"),
        Snippet("\\emph", "\\emph{$S$C}"),
        Snippet("itemize", "\\begin{itemize}\n  \\item $S$C\n\\end{itemize}"),
        Snippet("figure", "\\begin{figure}[h]\n  \\centering\n  \\includegraphics[width=0.8\\linewidth]{$C}\n  \\caption{}\n  \\label{fig:}\n\\end{figure}"),
        Snippet("\\includegraphics", "\\includegraphics[width=0.8\\linewidth]{$C}"),
        Snippet("\\label", "\\label{$C}"),
        Snippet("\\ref", "\\ref{$C}"),
        Snippet("\\cite", "\\cite{$C}"),
        Snippet("^{}", "^{$S$C}"),
        Snippet("_{}", "_{$S$C}"),
        Snippet("\\sqrt", "\\sqrt{$S$C}"),
    )

    /** Inserts [snippet] at the caret, wrapping any selection, and places the caret at its marker. */
    fun apply(state: EditState, snippet: Snippet): EditState {
        val start = minOf(state.selStart, state.selEnd).coerceIn(0, state.text.length)
        val end = maxOf(state.selStart, state.selEnd).coerceIn(0, state.text.length)
        val selected = state.text.substring(start, end)
        var body = snippet.template.replace(Snippet.SELECTION, selected)
        var caret = body.indexOf(Snippet.CURSOR)
        if (caret < 0) caret = body.length else body = body.removeRange(caret, caret + Snippet.CURSOR.length)
        val text = state.text.substring(0, start) + body + state.text.substring(end)
        return EditState(text, start + caret)
    }

    /** Inserts plain text at the caret (used for \includegraphics after an image import). */
    fun insert(state: EditState, text: String): EditState {
        val start = minOf(state.selStart, state.selEnd).coerceIn(0, state.text.length)
        val end = maxOf(state.selStart, state.selEnd).coerceIn(0, state.text.length)
        return EditState(state.text.substring(0, start) + text + state.text.substring(end), start + text.length)
    }
}
