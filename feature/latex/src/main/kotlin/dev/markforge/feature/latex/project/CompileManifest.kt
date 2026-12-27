package dev.markforge.feature.latex.project

import dev.markforge.core.model.LatexFile

/** What the engine page fetches for one compile: every source file, as text or bytes. */
object CompileManifest {
    val TEXT_EXTENSIONS = setOf("tex", "ltx", "bib", "sty", "cls", "bst", "def", "cfg", "clo", "txt", "dtx", "ins", "bbx", "cbx", "lbx", "csv", "dat")

    data class Entry(val path: String, val text: Boolean, val dir: Boolean)

    fun entries(files: List<LatexFile>, mainFile: String): List<Entry> {
        val outputPdf = mainFile.substringBeforeLast('.') + ".pdf"
        return files.filter { f ->
            val ext = f.relativePath.substringAfterLast('.', "").lowercase()
            f.isDirectory || (ext !in LatexProjectStore.BUILD_EXTENSIONS && f.relativePath != outputPdf && !f.relativePath.endsWith(".part"))
        }.map { f ->
            val ext = f.relativePath.substringAfterLast('.', "").lowercase()
            Entry(f.relativePath, !f.isDirectory && ext in TEXT_EXTENSIONS, f.isDirectory)
        }
    }

    /**
     * [extras] are the files of packages downloaded on the phone (relative to their texmf-dist),
     * [extrasVersion] changes whenever that set changes.
     */
    fun toJson(entries: List<Entry>, mainFile: String, maxPasses: Int, extras: List<String> = emptyList(), extrasVersion: String = "", preamble: String = "", stopOnMissing: Boolean = false): String {
        fun q(s: String) = buildString {
            append('"')
            s.forEach { c ->
                when (c) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
                }
            }
            append('"')
        }
        val files = entries.joinToString(",") { e -> """{"path":${q(e.path)},"text":${e.text},"dir":${e.dir}}""" }
        val extraFiles = extras.joinToString(",") { q(it) }
        return """{"main":${q(mainFile)},"maxPasses":$maxPasses,"files":[$files],"extras":{"version":${q(extrasVersion)},"files":[$extraFiles]},"preamble":${q(preamble)},"stopOnMissing":$stopOnMissing}"""
    }
}
