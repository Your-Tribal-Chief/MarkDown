package dev.markforge.feature.latex.log

import dev.markforge.core.model.CompileError
import dev.markforge.core.model.Severity

/**
 * Turns a pdfTeX log (run with --file-line-error) into errors, warnings and bad boxes with
 * file and line numbers, plus plain-language hints for the common failures.
 */
object TexLogParser {
    private val fileLineError = Regex("^(?:\\./)?([^:\\s][^:]*\\.(?:tex|ltx|sty|cls|bib|def|cfg|clo)):(\\d+): (.+)$")
    private val bangError = Regex("^! (.+)$")
    private val pdfTexError = Regex("^!pdfTeX error: [^(]*\\(file ([^)]+)\\): (.+)$")
    private val contextLine = Regex("^l\\.(\\d+) ?(.*)$")
    private val latexWarning = Regex("^(?:LaTeX|Package ([A-Za-z0-9_-]+)|Class ([A-Za-z0-9_-]+)) Warning: (.+)$")
    private val inputLine = Regex("on input line (\\d+)\\.?")
    private val badBox = Regex("^((?:Over|Under)full \\\\[hv]box .*?) (?:in paragraph at lines (\\d+)--\\d+|detected at line (\\d+)|in alignment at lines (\\d+)--\\d+|has occurred while \\\\output is active)")
    private val fileNotFound = Regex("File `([^']+)' not found")
    private val fontNotFound = Regex("Font (\\S+) at \\d+ not found")

    private val noise = listOf("==> Fatal error occurred", "Emergency stop", "Font shape", "Size substitutions", "There were undefined references", "Label(s) may have changed")

    fun parse(log: String): List<CompileError> {
        val lines = log.replace("\r\n", "\n").split('\n')
        val out = LinkedHashSet<CompileError>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val fle = fileLineError.matchEntire(line)
            val bang = if (fle == null) bangError.matchEntire(line) else null
            val pdfErr = pdfTexError.matchEntire(line)
            when {
                pdfErr != null -> {
                    val msg = pdfErr.groupValues[2]
                    out += CompileError(msg, Severity.ERROR, hint = hintFor(msg, null))
                }
                fle != null -> {
                    val msg = fle.groupValues[3].trim()
                    if (noise.none { msg.startsWith(it) }) {
                        val context = followingContext(lines, i)
                        out += CompileError(
                            message = msg.removePrefix("LaTeX Error: ").removeSuffix("."),
                            severity = Severity.ERROR,
                            file = fle.groupValues[1].removePrefix("./"),
                            line = fle.groupValues[2].toInt(),
                            hint = hintFor(msg, context?.second),
                        )
                    } else if (msg.startsWith("Emergency stop")) {
                        // "! LaTeX Error: File `x.sty' not found." gets its line from the Emergency stop that follows.
                        val pending = out.lastOrNull { it.severity == Severity.ERROR && it.file == null }
                        if (pending != null) {
                            out.remove(pending)
                            out += pending.copy(file = fle.groupValues[1].removePrefix("./"), line = pending.line ?: fle.groupValues[2].toInt())
                        }
                    }
                }
                bang != null && !line.startsWith("!pdfTeX") -> {
                    val msg = bang.groupValues[1].trim()
                    if (noise.none { msg.startsWith(it) }) {
                        val context = followingContext(lines, i)
                        out += CompileError(
                            message = msg.removePrefix("LaTeX Error: ").removeSuffix("."),
                            severity = Severity.ERROR,
                            line = context?.first,
                            hint = hintFor(msg, context?.second),
                        )
                    }
                }
                else -> {
                    val w = latexWarning.matchEntire(line)
                    if (w != null) {
                        // Package warnings continue on lines starting with "(pkgname)".
                        val pkg = w.groupValues[1].ifEmpty { w.groupValues[2] }
                        val text = StringBuilder(w.groupValues[3].trim())
                        var j = i + 1
                        while (pkg.isNotEmpty() && j < lines.size && lines[j].startsWith("($pkg)")) {
                            text.append(' ').append(lines[j].removePrefix("($pkg)").trim())
                            j++
                        }
                        var full = text.toString()
                        if (!full.contains("input line") && j < lines.size && inputLine.containsMatchIn(lines[j])) full += " " + lines[j].trim()
                        if (noise.none { full.startsWith(it) }) {
                            val lineNo = inputLine.find(full)?.groupValues?.get(1)?.toIntOrNull()
                            val message = full.replace(inputLine, "").trim().trimEnd('.', ' ')
                            out += CompileError(if (pkg.isNotEmpty()) "$pkg: $message" else message, Severity.WARNING, line = lineNo, hint = hintFor(message, null))
                        }
                    } else {
                        val b = badBox.find(line)
                        if (b != null) {
                            val n = b.groupValues.drop(2).firstOrNull { it.isNotEmpty() }?.toIntOrNull()
                            out += CompileError(b.groupValues[1], Severity.BADBOX, line = n)
                        }
                    }
                }
            }
            i++
        }
        return out.toList()
    }

    /** The "l.<n> <text>" line TeX prints a few lines after an error. */
    private fun followingContext(lines: List<String>, from: Int): Pair<Int, String>? {
        for (k in from + 1 until minOf(lines.size, from + 12)) {
            contextLine.matchEntire(lines[k])?.let { return it.groupValues[1].toInt() to it.groupValues[2] }
        }
        return null
    }

    fun hintFor(message: String, context: String?): String? {
        fileNotFound.find(message)?.let { m ->
            val name = m.groupValues[1]
            return when {
                name.endsWith(".sty") || name.endsWith(".cls") ->
                    "${name.substringBeforeLast('.')} isn't in the app or in TeX Live. Import $name into this project, or remove it from the preamble."
                else -> "MarkForge can't find $name in this project. Check the file name and folder (paths are case-sensitive)."
            }
        }
        if (fontNotFound.containsMatchIn(message)) {
            return "This font needs METAFONT, which can't run on the phone. Add \\usepackage[T1]{fontenc} and \\usepackage{lmodern} to the preamble."
        }
        return when {
            message.contains("Unknown graphics extension: .eps") || (message.contains("-eps-converted-to.pdf") && message.contains("not found")) ->
                "pdfLaTeX can't read .eps images on the phone. Convert the image to PDF or PNG and include that."
            message.startsWith("Undefined control sequence") -> {
                val cs = context?.trim()?.let { ctx -> Regex("\\\\[A-Za-z@]+").findAll(ctx).lastOrNull()?.value }
                if (cs != null) "$cs isn't defined. Check the spelling, or load the package that provides it." else "A command isn't defined. Check the spelling, or load the package that provides it."
            }
            message.startsWith("Missing \$ inserted") -> "Math like ^, _ or \\alpha must be inside \$…\$ (or \\( … \\))."
            message.startsWith("File ended while scanning use of") -> "A { has no matching }. Check the braces near this line."
            message.startsWith("Extra }, or forgotten") -> "There's a } without a matching {."
            message.contains("Environment") && message.contains("undefined") -> "This environment isn't defined. Load its package or check the spelling."
            message.contains("\\begin{") && message.contains("ended by \\end{") -> "A \\begin{…} and \\end{…} don't match."
            message.startsWith("Reference") && message.contains("undefined") -> "No \\label with this name. Check the spelling of the label."
            message.startsWith("Citation") && message.contains("undefined") -> "This key isn't in your .bib file, or \\bibliography{…} is missing."
            else -> null
        }
    }
}
