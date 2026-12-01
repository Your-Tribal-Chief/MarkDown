package dev.markforge.feature.latex.editor

enum class TokenKind { COMMAND, COMMENT, MATH, BRACE, ENVIRONMENT, NUMBER }

data class Token(val start: Int, val end: Int, val kind: TokenKind)

/** Single linear pass over the source; good enough for live highlighting while typing. */
object LatexHighlighter {
    fun tokenize(text: String): List<Token> {
        val out = ArrayList<Token>()
        val n = text.length
        var i = 0
        var mathStart = -1
        var mathDelim = ""
        fun closeMath(endExclusive: Int) {
            if (mathStart >= 0) out += Token(mathStart, endExclusive, TokenKind.MATH)
            mathStart = -1
            mathDelim = ""
        }
        while (i < n) {
            val c = text[i]
            when {
                c == '%' -> {
                    val end = text.indexOf('\n', i).let { if (it < 0) n else it }
                    out += Token(i, end, TokenKind.COMMENT)
                    i = end
                }
                c == '\\' && i + 1 < n -> {
                    val next = text[i + 1]
                    when {
                        next == '[' || next == '(' -> {
                            if (mathStart < 0) {
                                mathStart = i
                                mathDelim = if (next == '[') "\\]" else "\\)"
                            }
                            i += 2
                        }
                        (next == ']' && mathDelim == "\\]") || (next == ')' && mathDelim == "\\)") -> {
                            closeMath(i + 2)
                            i += 2
                        }
                        next.isLetter() || next == '@' -> {
                            var j = i + 1
                            while (j < n && (text[j].isLetter() || text[j] == '@')) j++
                            val name = text.substring(i + 1, j)
                            if (mathStart < 0) out += Token(i, j, TokenKind.COMMAND)
                            if ((name == "begin" || name == "end") && j < n && text[j] == '{') {
                                val close = text.indexOf('}', j)
                                if (close > j) {
                                    out += Token(j + 1, close, TokenKind.ENVIRONMENT)
                                    i = close
                                    continue
                                }
                            }
                            i = j
                        }
                        else -> {
                            if (mathStart < 0) out += Token(i, i + 2, TokenKind.COMMAND)
                            i += 2
                        }
                    }
                }
                c == '$' -> {
                    val dbl = i + 1 < n && text[i + 1] == '$'
                    val delim = if (dbl) "$$" else "$"
                    if (mathStart < 0) {
                        mathStart = i
                        mathDelim = delim
                    } else if (mathDelim == delim) {
                        closeMath(i + delim.length)
                    }
                    i += delim.length
                }
                c == '{' || c == '}' || c == '[' || c == ']' -> {
                    if (mathStart < 0) out += Token(i, i + 1, TokenKind.BRACE)
                    i++
                }
                c.isDigit() && mathStart < 0 -> {
                    var j = i
                    while (j < n && (text[j].isDigit() || text[j] == '.')) j++
                    out += Token(i, j, TokenKind.NUMBER)
                    i = j
                }
                c == '\n' && mathStart >= 0 && (mathDelim == "$") && i + 1 < n && text[i + 1] == '\n' -> {
                    // Inline math never spans a blank line: stop highlighting instead of painting the page.
                    closeMath(i)
                    i++
                }
                else -> i++
            }
        }
        if (mathStart >= 0) closeMath(n)
        return out
    }
}
