package dev.markforge.feature.markdown.render

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One math expression pulled out of the Markdown. Short field names keep the WebView payload small. */
@Serializable
data class MathSegment(
    @SerialName("t") val tex: String,
    @SerialName("d") val display: Boolean,
)

data class NormalizedMarkdown(val markdown: String, val math: List<MathSegment>)

/**
 * Pulls every math expression out of Markdown *before* it is parsed, replacing each with a
 * private-use placeholder (`\uE000<n>\uE001`). Without this, Markdown would eat `\\` line breaks,
 * turn `_` into emphasis and split tables on `|` inside formulas.
 *
 * Recognized (the forms ChatGPT, Claude and Gemini produce):
 * `$…$`, `$$…$$`, `\(…\)`, `\[…\]`, and bare `\begin{align}`-style environments at line start.
 * Fenced code blocks and inline code spans are copied untouched, so `$` in code is never math.
 * Inline `$` follows Pandoc's rules so prices like "$5 and $10" stay text.
 */
object MathNormalizer {
    const val OPEN = '\uE000'
    const val CLOSE = '\uE001'

    private val fenceOpen = Regex("^((?:[ \\t]*>)*[ \\t]*)(`{3,}|~{3,})(.*)$")
    private val beginEnv = Regex("^\\\\begin\\{([A-Za-z]+\\*?)\\}")
    private val mathEnvs = setOf(
        "equation", "align", "gather", "multline", "eqnarray", "alignat", "flalign",
        "aligned", "gathered", "split", "cases", "matrix", "pmatrix", "bmatrix", "vmatrix", "Vmatrix",
    ).flatMap { listOf(it, "$it*") }.toSet()

    fun placeholder(index: Int) = "$OPEN$index$CLOSE"

    private val banglaSection = Regex("^[০-৯]{1,2}[.)]\\s+\\S.*")
    private val banglaSubsection = Regex("^[ক-ঞ]\\)\\s+\\S.*")

    /**
     * Copied answers often lose their heading markers but keep Bangla numbering ("১. …", "ক) …").
     * Markdown doesn't treat Bangla digits as a list, so such lines would run into the paragraph
     * above. A short standalone line like that, not ending a sentence, becomes a heading.
     */
    internal fun promoteHeading(line: String): String {
        if (line.length > 110 || line.isBlank() || line.trimEnd().last() in "।.!?:;,") return line
        return when {
            banglaSection.matches(line) -> "### $line"
            banglaSubsection.matches(line) -> "#### $line"
            else -> line
        }
    }

    private val tableRow = Regex("^\\s{0,3}\\|.*\\|.*$")
    private val tableDelimiter = Regex("^\\s{0,3}\\|?\\s*:?-{3,}:?\\s*(\\|\\s*:?-{3,}:?\\s*)*\\|?\\s*$")

    fun normalize(source: String): NormalizedMarkdown {
        val text = source.replace("\r\n", "\n").replace('\r', '\n')
            .replace(OPEN.toString(), "").replace(CLOSE.toString(), "")
        val out = StringBuilder(text.length + 16)
        val math = ArrayList<MathSegment>()
        val prose = StringBuilder()
        // A trailing newline must not become an extra empty line.
        val lines = text.split('\n').let { if (text.endsWith('\n')) it.dropLast(1) else it }

        fun flush() {
            if (prose.isNotEmpty()) {
                processProse(prose.toString(), out, math)
                prose.setLength(0)
            }
        }

        var i = 0
        var previousProse: String? = null
        var inTable = false
        while (i < lines.size) {
            val line = lines[i]
            val open = fenceOpen.matchEntire(line)
            val isFence = open != null && !(open.groupValues[2][0] == '`' && open.groupValues[3].contains('`'))
            if (!isFence) {
                // Copied LLM answers often lose the blank line before a table; without it Markdown
                // swallows the table into the previous paragraph or list item.
                val startsTable = tableRow.matches(line) && i + 1 < lines.size && tableDelimiter.matches(lines[i + 1])
                if (startsTable && previousProse != null && previousProse.isNotBlank() && !tableRow.matches(previousProse)) {
                    prose.append('\n')
                }
                // ...and the blank line after it: otherwise every following line becomes a table row.
                if (inTable && line.isNotBlank() && !line.contains('|')) {
                    prose.append('\n')
                    inTable = false
                }
                if (startsTable) inTable = true
                if (line.isBlank()) inTable = false
                prose.append(promoteHeading(line)).append('\n')
                previousProse = line
                i++
                continue
            }
            previousProse = null
            inTable = false
            flush()
            val marker = open!!.groupValues[2]
            val close = Regex("^(?:[ \\t]*>)*[ \\t]*${if (marker[0] == '`') "`" else "~"}{${marker.length},}[ \\t]*$")
            out.append(line).append('\n')
            i++
            while (i < lines.size) {
                out.append(lines[i]).append('\n')
                val closed = close.matches(lines[i])
                i++
                if (closed) break
            }
        }
        flush()
        if (!text.endsWith('\n') && out.isNotEmpty() && out[out.length - 1] == '\n') out.setLength(out.length - 1)
        return NormalizedMarkdown(out.toString(), math)
    }

    private fun processProse(s: String, finalOut: StringBuilder, math: MutableList<MathSegment>) {
        val n = s.length
        var i = 0
        // Plain text between code spans and delimited math collects here; flush() scans it for
        // bare LaTeX (math pasted without its $ delimiters) before it reaches the output.
        val out = StringBuilder()

        fun flush() {
            if (out.isEmpty()) return
            BareMath.wrap(out.toString(), finalOut, math)
            out.setLength(0)
        }

        fun emit(tex: String, display: Boolean) {
            flush()
            finalOut.append(placeholder(math.size))
            math.add(MathSegment(tex, display))
        }

        while (i < n) {
            val c = s[i]
            when {
                c == '`' -> {
                    val run = runLength(s, i, '`')
                    val end = findBacktickClose(s, i + run, run)
                    if (end >= 0) {
                        flush()
                        finalOut.append(s, i, end + run)
                        i = end + run
                    } else {
                        out.append(s, i, i + run)
                        i += run
                    }
                }
                c == '\\' && s.startsWith("\\begin{", i) && atLineStart(s, i) -> {
                    val env = beginEnv.find(s.substring(i, minOf(n, i + 40)))?.groupValues?.get(1)
                    val endTag = "\\end{$env}"
                    val end = if (env != null && env in mathEnvs) s.indexOf(endTag, i) else -1
                    if (end >= 0) {
                        emit(s.substring(i, end + endTag.length), true)
                        i = end + endTag.length
                    } else {
                        out.append("\\b")
                        i += 2
                    }
                }
                c == '\\' && i + 1 < n -> {
                    when (s[i + 1]) {
                        '[' -> {
                            val end = findUnescaped(s, "\\]", i + 2)
                            if (end >= 0) {
                                emit(s.substring(i + 2, end), true)
                                i = end + 2
                            } else {
                                out.append("\\[")
                                i += 2
                            }
                        }
                        '(' -> {
                            val end = findUnescaped(s, "\\)", i + 2)
                            if (end >= 0 && !s.substring(i + 2, end).contains("\n\n")) {
                                emit(s.substring(i + 2, end), false)
                                i = end + 2
                            } else {
                                out.append("\\(")
                                i += 2
                            }
                        }
                        else -> {
                            // Keep every other escape (\$, \*, \\ …) as written.
                            out.append(c).append(s[i + 1])
                            i += 2
                        }
                    }
                }
                c == '$' && i + 1 < n && s[i + 1] == '$' -> {
                    val end = findDollarDollar(s, i + 2)
                    if (end >= 0 && s.substring(i + 2, end).isNotBlank()) {
                        emit(s.substring(i + 2, end), true)
                        i = end + 2
                    } else {
                        out.append("$$")
                        i += 2
                    }
                }
                c == '$' -> {
                    val end = findInlineDollarClose(s, i)
                    if (end >= 0) {
                        emit(s.substring(i + 1, end), false)
                        i = end + 1
                    } else {
                        out.append('$')
                        i++
                    }
                }
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        flush()
    }

    private fun runLength(s: String, from: Int, ch: Char): Int {
        var k = from
        while (k < s.length && s[k] == ch) k++
        return k - from
    }

    /** Start index of a backtick run of exactly [run] characters, or -1. */
    private fun findBacktickClose(s: String, from: Int, run: Int): Int {
        var k = from
        while (k < s.length) {
            if (s[k] == '`') {
                val len = runLength(s, k, '`')
                if (len == run) return k
                k += len
            } else {
                k++
            }
        }
        return -1
    }

    private fun isEscaped(s: String, index: Int): Boolean {
        var backslashes = 0
        var k = index - 1
        while (k >= 0 && s[k] == '\\') {
            backslashes++
            k--
        }
        return backslashes % 2 == 1
    }

    private fun findUnescaped(s: String, token: String, from: Int): Int {
        var k = s.indexOf(token, from)
        while (k >= 0 && isEscaped(s, k)) k = s.indexOf(token, k + 1)
        return k
    }

    private fun findDollarDollar(s: String, from: Int): Int {
        var k = s.indexOf("$$", from)
        while (k >= 0 && isEscaped(s, k)) k = s.indexOf("$$", k + 1)
        return k
    }

    /** Pandoc rule: `$` must be followed by non-space; closing `$` preceded by non-space and not followed by a digit. */
    private fun findInlineDollarClose(s: String, open: Int): Int {
        val n = s.length
        if (open + 1 >= n || s[open + 1].isWhitespace()) return -1
        var k = open + 1
        while (k < n) {
            val ch = s[k]
            if (ch == '\n' && k + 1 < n && s[k + 1] == '\n') return -1
            if (ch == '\\') {
                k += 2
                continue
            }
            if (ch == '$') {
                val validClose = !s[k - 1].isWhitespace() && (k + 1 >= n || !s[k + 1].isDigit())
                if (validClose && k > open + 1) return k
                if (k + 1 < n && s[k + 1] == '$') return -1
            }
            k++
        }
        return -1
    }

    private fun atLineStart(s: String, index: Int): Boolean {
        var k = index - 1
        while (k >= 0 && s[k] != '\n') {
            if (!s[k].isWhitespace() && s[k] != '>') return false
            k--
        }
        return true
    }
}
