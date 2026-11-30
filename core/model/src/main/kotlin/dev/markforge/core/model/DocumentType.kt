package dev.markforge.core.model

/** Kinds of files MarkForge knows how to open. */
enum class DocumentType(val extensions: Set<String>, val mimeTypes: Set<String>) {
    MARKDOWN(setOf("md", "markdown", "mdown", "mkd", "mkdn"), setOf("text/markdown", "text/x-markdown")),
    TEX(setOf("tex", "ltx", "latex"), setOf("application/x-tex", "text/x-tex", "application/x-latex", "text/x-latex")),
    BIB(setOf("bib"), setOf("application/x-bibtex", "text/x-bibtex")),
    PDF(setOf("pdf"), setOf("application/pdf")),
    TEXT(setOf("txt", "text"), setOf("text/plain")),
    UNKNOWN(emptySet(), emptySet());

    val isText: Boolean get() = this == MARKDOWN || this == TEX || this == BIB || this == TEXT

    companion object {
        /** Extension of [fileName] in lower case, or null when there is none. */
        fun extensionOf(fileName: String?): String? {
            val name = fileName?.substringAfterLast('/')?.trim().orEmpty()
            val dot = name.lastIndexOf('.')
            if (dot <= 0 || dot == name.length - 1) return null
            return name.substring(dot + 1).lowercase()
        }

        /**
         * Resolves a type from a file name and MIME type. A known extension wins, because
         * many apps (WhatsApp, Telegram, Downloads) send `.md` files as `text/plain` or
         * `application/octet-stream`.
         */
        fun resolve(mimeType: String?, fileName: String?): DocumentType {
            val ext = extensionOf(fileName)
            if (ext != null) entries.firstOrNull { ext in it.extensions }?.let { return it }
            val mime = mimeType?.substringBefore(';')?.trim()?.lowercase()
            if (mime != null) entries.firstOrNull { mime in it.mimeTypes }?.let { return it }
            return UNKNOWN
        }
    }
}
