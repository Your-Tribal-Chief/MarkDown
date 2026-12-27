package dev.markforge.feature.latex.engine

/**
 * Reads LaTeX source for the files of the TeX distribution it will ask for: classes, packages,
 * TikZ libraries, Beamer themes, languages, bibliography styles. This finds nearly everything a
 * project needs before the first compile, so its packages are downloaded together instead of one
 * per failed compile (TeX stops at the first missing package and can't say what comes after it).
 */
object TexDependencies {
    /**
     * File names [source] asks for. In a file of the TeX distribution ([fromPackage]) only commands
     * at the start of a line count: indented ones are usually conditional (XeTeX, options, old kernels).
     */
    fun requested(source: String, fromPackage: Boolean = false): Set<String> {
        val out = LinkedHashSet<String>()
        val text = stripComments(source)
        for (m in COMMAND.findAll(text)) {
            if (fromPackage && m.range.first > 0 && text[m.range.first - 1] != '\n') continue
            val cursor = Cursor(text, m.range.last + 1)
            val options = cursor.group('[', ']').orEmpty()
            val names = (cursor.group('{', '}') ?: continue).split(',').map { it.trim() }.filter { it.matches(NAME) }
            when (m.groupValues[1]) {
                "usepackage", "RequirePackage", "RequirePackageWithOptions" -> for (n in names) {
                    out += "$n.sty"
                    val opts = splitOptions(options)
                    when (n) {
                        "babel" -> opts.forEach { (k, v) -> if (v == null && k.matches(NAME)) out += "$k.ldf" }
                        "fontenc" -> opts.forEach { (k, _) -> if (k.matches(NAME)) out += "${k.lowercase()}enc.def" }
                        "biblatex" -> {
                            opts["style"]?.let { out += "$it.bbx"; out += "$it.cbx" }
                            opts["bibstyle"]?.let { out += "$it.bbx" }
                            opts["citestyle"]?.let { out += "$it.cbx" }
                        }
                        // Fonts these take from other packages; TeX would only miss them once it typesets.
                        "newtxtext" -> out += "qtmr.pfb"
                        "newpxtext" -> { out += "qplr.pfb"; out += "ntx-ec-lf.enc" }
                        // The app has tcolorbox, but its skins library loads a package it doesn't have.
                        "tcolorbox" -> if (opts.keys.any { it in setOf("most", "many", "all", "skins") }) out += "tikzfill.image.sty"
                    }
                }
                "documentclass", "LoadClass", "LoadClassWithOptions" -> names.forEach { out += "$it.cls" }
                "usetikzlibrary" -> names.forEach { out += "tikzlibrary$it.code.tex" }
                "usepgfplotslibrary" -> names.forEach { out += "tikzlibrarypgfplots.$it.code.tex" }
                "usetheme" -> names.forEach { out += "beamertheme$it.sty" }
                "usecolortheme" -> names.forEach { out += "beamercolortheme$it.sty" }
                "usefonttheme" -> names.forEach { out += "beamerfonttheme$it.sty" }
                "useinnertheme" -> names.forEach { out += "beamerinnertheme$it.sty" }
                "useoutertheme" -> names.forEach { out += "beameroutertheme$it.sty" }
                "tcbuselibrary" -> if (names.any { it in setOf("most", "many", "all", "skins") }) out += "tikzfill.image.sty"
                "bibliographystyle" -> names.forEach { out += "$it.bst" }
            }
        }
        // Plain "\input binhex" loads a TeX file of another package (in a project it's the user's own file).
        if (fromPackage) INPUT.findAll(text).forEach { out += it.groupValues[1].let { n -> if ('.' in n) n else "$n.tex" } }
        return out
    }

    private val COMMAND = Regex(
        "\\\\(usepackage|RequirePackageWithOptions|RequirePackage|documentclass|LoadClassWithOptions|LoadClass|usetikzlibrary|usepgfplotslibrary|tcbuselibrary|" +
            "usetheme|usecolortheme|usefonttheme|useinnertheme|useoutertheme|bibliographystyle)(?![A-Za-z@])",
    )
    private val INPUT = Regex("(?m)^\\\\input\\s*\\{?\\s*([A-Za-z0-9_.-]+)")
    private val NAME = Regex("[A-Za-z0-9_.+-]+")

    /** Drops "% …" comments (not "\%"), and the document's text after \end{document}. */
    private fun stripComments(source: String): String = buildString(source.length) {
        for (line in source.lineSequence()) {
            var i = 0
            while (i < line.length) {
                val c = line[i]
                if (c == '\\' && i + 1 < line.length) { i += 2; continue }
                if (c == '%') break
                i++
            }
            append(line, 0, minOf(i, line.length)).append('\n')
        }
    }

    private class Cursor(private val s: String, private var i: Int) {
        /** The balanced group that starts here (after spaces), without its delimiters; null if there is none. */
        fun group(open: Char, close: Char): String? {
            var p = i
            while (p < s.length && s[p].isWhitespace()) p++
            if (p >= s.length || s[p] != open) return null
            var depth = 0
            for (q in p + 1 until s.length) {
                val c = s[q]
                if (c == close && depth == 0) {
                    i = q + 1
                    return s.substring(p + 1, q)
                }
                if (c == '{') depth++ else if (c == '}') depth--
            }
            return null
        }
    }

    /** "a, style=ieee, main=english" -> {a: null, style: ieee, main: english} (nested braces kept together). */
    private fun splitOptions(options: String): Map<String, String?> {
        val out = LinkedHashMap<String, String?>()
        var depth = 0
        val part = StringBuilder()
        fun flush() {
            val p = part.toString().trim()
            part.clear()
            if (p.isEmpty()) return
            val eq = p.indexOf('=')
            if (eq < 0) out[p] = null else out[p.substring(0, eq).trim()] = p.substring(eq + 1).trim().removeSurrounding("{", "}")
        }
        for (c in options) {
            if (c == '{') depth++ else if (c == '}') depth--
            if (c == ',' && depth == 0) flush() else part.append(c)
        }
        flush()
        // babel's main=<language> names a language too.
        out["main"]?.let { if (it !in out) out[it] = null }
        return out
    }
}
