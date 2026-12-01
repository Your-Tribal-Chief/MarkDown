package dev.markforge.feature.markdown.render

/**
 * Finds LaTeX that was pasted *without* math delimiters (several apps drop the `$` when you copy
 * an answer) and turns it back into math.
 *
 * A span starts at a known math command (`\le`, `\frac`, `\kappa`, …) or a `^{…}` / `_{…}` and grows
 * over math-looking tokens: commands, `{…}` groups, single letters, digits, operators, brackets
 * and spaces. It stops at ordinary words (two or more letters), any non-Latin text (Bangla etc.),
 * table pipes, emphasis markers and line breaks, then drops unbalanced brackets and trailing
 * punctuation. Text without a math command is never touched.
 */
internal object BareMath {
    val COMMANDS: Set<String> = setOf(
        // Greek
        "alpha", "beta", "gamma", "delta", "epsilon", "varepsilon", "zeta", "eta", "theta", "vartheta", "iota", "kappa",
        "lambda", "mu", "nu", "xi", "pi", "varpi", "rho", "varrho", "sigma", "varsigma", "tau", "upsilon", "phi", "varphi",
        "chi", "psi", "omega", "Gamma", "Delta", "Theta", "Lambda", "Xi", "Pi", "Sigma", "Upsilon", "Phi", "Psi", "Omega",
        // relations and operators
        "le", "leq", "ge", "geq", "ne", "neq", "approx", "equiv", "sim", "simeq", "cong", "propto", "ll", "gg",
        "in", "notin", "ni", "subset", "subseteq", "supset", "supseteq", "cup", "cap", "setminus", "emptyset", "varnothing",
        "forall", "exists", "neg", "land", "lor", "wedge", "vee", "to", "rightarrow", "leftarrow", "Rightarrow",
        "Leftarrow", "leftrightarrow", "Leftrightarrow", "iff", "implies", "mapsto", "infty", "partial", "nabla",
        "pm", "mp", "times", "cdot", "cdots", "ldots", "dots", "vdots", "ddots", "div", "circ", "bullet", "oplus", "otimes",
        "mid", "nmid", "parallel", "perp", "angle", "triangle", "deg", "prime",
        // big operators and functions
        "sum", "prod", "coprod", "int", "iint", "oint", "lim", "limsup", "liminf", "max", "min", "sup", "inf",
        "log", "ln", "lg", "exp", "sin", "cos", "tan", "cot", "sec", "csc", "arcsin", "arccos", "arctan", "sinh", "cosh",
        "tanh", "det", "dim", "ker", "gcd", "lcm", "Pr", "arg", "binom", "choose", "frac", "dfrac", "tfrac", "sqrt",
        // decorations and fonts
        "overline", "underline", "hat", "widehat", "bar", "vec", "tilde", "widetilde", "dot", "ddot", "overrightarrow",
        "mathbb", "mathcal", "mathbf", "mathrm", "mathit", "mathfrak", "mathsf", "boldsymbol", "operatorname",
        // delimiters
        "lceil", "rceil", "lfloor", "rfloor", "langle", "rangle", "left", "right", "big", "Big", "bigg", "Bigg",
    )

    private enum class T { CMD, GROUP, LETTER, DIGITS, OP, PUNCT, OPEN, CLOSE, SPACE, STOP }

    private data class Tok(val start: Int, val end: Int, val type: T, val trigger: Boolean)

    fun wrap(text: String, out: StringBuilder, math: MutableList<MathSegment>) {
        if (text.indexOf('\\') < 0 && text.indexOf('^') < 0 && text.indexOf('_') < 0) {
            out.append(text)
            return
        }
        val toks = tokenize(text)
        val spans = ArrayList<IntRange>() // token index ranges
        var t = 0
        while (t < toks.size) {
            if (!toks[t].trigger) {
                t++
                continue
            }
            var a = t
            var b = t
            while (a - 1 >= 0 && toks[a - 1].type != T.STOP) a--
            while (b + 1 < toks.size && toks[b + 1].type != T.STOP) b++
            trim(text, toks, a, b)?.let { spans += it }
            t = b + 1
        }
        var pos = 0
        for (r in spans) {
            val s = toks[r.first].start
            val e = toks[r.last].end
            if (looksLikeFileName(text, s, e)) continue
            out.append(text, pos, s)
            out.append(MathNormalizer.placeholder(math.size))
            math.add(MathSegment(text.substring(s, e), false))
            pos = e
        }
        out.append(text, pos, text.length)
    }

    /** Shrinks [a, b] until both ends are math (no edge spaces, punctuation or unmatched brackets). */
    private fun trim(text: String, toks: List<Tok>, first: Int, last: Int): IntRange? {
        var a = first
        var b = last
        var changed = true
        while (changed && a <= b) {
            changed = false
            val ta = toks[a]
            val tb = toks[b]
            when {
                ta.type == T.SPACE || ta.type == T.PUNCT || ta.type == T.CLOSE || (ta.type == T.OP && text[ta.start] in "/=<>&~" && !ta.trigger) -> { a++; changed = true }
                tb.type == T.SPACE || tb.type == T.PUNCT || tb.type == T.OPEN || (tb.type == T.OP && text[tb.start] != '\'' && text[tb.start] != '!') -> { b--; changed = true }
                ta.type == T.OPEN && !closes(toks, a, b) -> { a++; changed = true }
                tb.type == T.CLOSE && !opens(toks, a, b) -> { b--; changed = true }
            }
        }
        if (a > b) return null
        // "x, \\alpha": a comma-separated piece with no math command isn't math ("…\\gamma(G), k-factors").
        while (true) {
            val cut = lastTopLevelComma(text, toks, a, b) ?: break
            if ((cut + 1..b).any { toks[it].trigger }) break
            b = cut - 1
        }
        while (true) {
            val cut = firstTopLevelComma(text, toks, a, b) ?: break
            if ((a until cut).any { toks[it].trigger }) break
            a = cut + 1
        }
        while (a <= b && toks[a].type == T.SPACE) a++
        while (a <= b && (toks[b].type == T.SPACE || toks[b].type == T.PUNCT)) b--
        // "(n-m \\le c)": brackets around the whole formula belong to the sentence, not the math.
        while (a < b && toks[a].type == T.OPEN && toks[b].type == T.CLOSE && matchOf(toks, a, b) == b) {
            a++
            b--
            while (a <= b && toks[a].type == T.SPACE) a++
            while (a <= b && toks[b].type == T.SPACE) b--
        }
        if (a > b || (a..b).none { toks[it].trigger }) return null
        return a..b
    }

    private fun matchOf(toks: List<Tok>, open: Int, limit: Int): Int {
        var depth = 0
        for (i in open..limit) {
            when (toks[i].type) {
                T.OPEN -> depth++
                T.CLOSE -> if (--depth == 0) return i
                else -> Unit
            }
        }
        return -1
    }

    private fun topLevelCommas(text: String, toks: List<Tok>, a: Int, b: Int): List<Int> {
        val out = ArrayList<Int>()
        var depth = 0
        for (i in a..b) {
            when (toks[i].type) {
                T.OPEN -> depth++
                T.CLOSE -> depth--
                T.PUNCT -> if (depth == 0 && text[toks[i].start] == ',') out += i
                else -> Unit
            }
        }
        return out
    }

    private fun lastTopLevelComma(text: String, toks: List<Tok>, a: Int, b: Int) = topLevelCommas(text, toks, a, b).lastOrNull()
    private fun firstTopLevelComma(text: String, toks: List<Tok>, a: Int, b: Int) = topLevelCommas(text, toks, a, b).firstOrNull()

    private fun depthBalance(toks: List<Tok>, a: Int, b: Int): IntArray {
        // [0] = unmatched opens, [1] = unmatched closes
        var open = 0
        var unmatchedClose = 0
        for (i in a..b) when (toks[i].type) {
            T.OPEN -> open++
            T.CLOSE -> if (open > 0) open-- else unmatchedClose++
            else -> Unit
        }
        return intArrayOf(open, unmatchedClose)
    }

    private fun closes(toks: List<Tok>, a: Int, b: Int) = depthBalance(toks, a, b)[0] == 0
    private fun opens(toks: List<Tok>, a: Int, b: Int) = depthBalance(toks, a, b)[1] == 0

    private fun tokenize(s: String): List<Tok> {
        val out = ArrayList<Tok>()
        val n = s.length
        val tableLine = BooleanArray(n)
        // Pipes in a table row are cell separators, never |absolute value| bars.
        var lineStart = 0
        while (lineStart < n) {
            val lineEnd = s.indexOf('\n', lineStart).let { if (it < 0) n else it }
            val isTable = s.substring(lineStart, lineEnd).trimStart().startsWith("|")
            for (k in lineStart until lineEnd) tableLine[k] = isTable
            lineStart = lineEnd + 1
        }
        var i = 0
        while (i < n) {
            val c = s[i]
            when {
                c == '\\' && i + 1 < n && s[i + 1].isAsciiLetter() -> {
                    var j = i + 1
                    while (j < n && s[j].isAsciiLetter()) j++
                    out += Tok(i, j, T.CMD, s.substring(i + 1, j) in COMMANDS)
                    i = j
                }
                c == '\\' && i + 1 < n && s[i + 1] in "{}|,;!: " -> {
                    out += Tok(i, i + 2, T.CMD, false)
                    i += 2
                }
                c == '{' -> {
                    val end = matchingBrace(s, i)
                    if (end < 0) {
                        out += Tok(i, i + 1, T.STOP, false)
                        i++
                    } else {
                        out += Tok(i, end + 1, T.GROUP, false)
                        i = end + 1
                    }
                }
                (c == '^' || c == '_') && i + 1 < n && (s[i + 1] == '{' || s[i + 1].isLetterOrDigit() && s[i + 1].code < 128) && i > 0 &&
                    (s[i - 1].isLetterOrDigit() && s[i - 1].code < 128 || s[i - 1] in ")}]'") -> {
                    // x_{…} / x^{…} always look like math. A single-character script (C_n, K_4, n^2)
                    // only counts after a standalone letter, digit or bracket, so snake_case words don't.
                    val singleChar = s[i + 1] != '{' && (i + 2 >= n || !(s[i + 2].isLetterOrDigit() && s[i + 2].code < 128))
                    val prev = out.lastOrNull()?.type
                    val trigger = s[i + 1] == '{' || (singleChar && prev in setOf(T.LETTER, T.DIGITS, T.CLOSE, T.GROUP, T.CMD))
                    out += Tok(i, i + 1, T.OP, trigger)
                    i++
                }
                c.isAsciiLetter() -> {
                    var j = i
                    while (j < n && s[j].isAsciiLetter()) j++
                    out += Tok(i, j, if (j - i == 1) T.LETTER else T.STOP, false)
                    i = j
                }
                c.isDigit() && c.code < 128 -> {
                    var j = i
                    while (j < n && (s[j].isDigit() && s[j].code < 128 || (s[j] == '.' && j + 1 < n && s[j + 1].isDigit()))) j++
                    out += Tok(i, j, T.DIGITS, false)
                    i = j
                }
                c == ' ' || c == '\t' -> {
                    var j = i
                    while (j < n && (s[j] == ' ' || s[j] == '\t')) j++
                    out += Tok(i, j, if (j - i > 2) T.STOP else T.SPACE, false)
                    i = j
                }
                c == '|' && !tableLine[i] -> { out += Tok(i, i + 1, T.OP, false); i++ }
                c in "+-=<>/'!~&" -> { out += Tok(i, i + 1, T.OP, false); i++ }
                // A semicolon separates formulas in prose ("k=2 \\to C_n; k=3 \\to Q_3").
                c == ';' -> { out += Tok(i, i + 1, T.STOP, false); i++ }
                c in ",.:" -> { out += Tok(i, i + 1, T.PUNCT, false); i++ }
                c == '(' || c == '[' -> { out += Tok(i, i + 1, T.OPEN, false); i++ }
                c == ')' || c == ']' -> { out += Tok(i, i + 1, T.CLOSE, false); i++ }
                else -> { out += Tok(i, i + 1, T.STOP, false); i++ }
            }
        }
        return out
    }

    private val doubleScript = Regex("[_^][A-Za-z0-9][_^]")

    /** "421_X_Y.pdf" or "my_v2.md": names, not math (and x_a_b would be a MathJax error anyway). */
    private fun looksLikeFileName(text: String, start: Int, end: Int): Boolean {
        val span = text.substring(start, end)
        if (doubleScript.containsMatchIn(span)) return true
        val after = text.substring(end, minOf(text.length, end + 6))
        return Regex("^\\.[A-Za-z]{2,5}\\b").containsMatchIn(after) && !span.contains('\\')
    }

    private fun matchingBrace(s: String, open: Int): Int {
        var depth = 0
        var i = open
        while (i < s.length) {
            when (s[i]) {
                '\\' -> i++
                '{' -> depth++
                '}' -> if (--depth == 0) return i
                '\n' -> return -1
            }
            i++
        }
        return -1
    }

    private fun Char.isAsciiLetter() = this in 'a'..'z' || this in 'A'..'Z'
}
