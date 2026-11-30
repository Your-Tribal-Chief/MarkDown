package dev.markforge.core.model

import kotlinx.serialization.Serializable

/** The kinds of files MarkForge knows how to open. */
@Serializable
enum class DocumentType {
    MARKDOWN, TEXT, LATEX, PDF, UNKNOWN;

    companion object {
        private val byExtension = mapOf(
            "md" to MARKDOWN, "markdown" to MARKDOWN, "mdown" to MARKDOWN, "mkd" to MARKDOWN,
            "txt" to TEXT,
            "tex" to LATEX, "latex" to LATEX,
            "pdf" to PDF,
        )

        private val byMime = mapOf(
            "text/markdown" to MARKDOWN,
            "text/x-markdown" to MARKDOWN,
            "text/plain" to TEXT,
            "application/x-tex" to LATEX,
            "application/x-latex" to LATEX,
            "text/x-tex" to LATEX,
            "text/x-latex" to LATEX,
            "application/pdf" to PDF,
        )

        fun fromExtension(ext: String?): DocumentType =
            byExtension[ext?.trim()?.trimStart('.')?.lowercase()] ?: UNKNOWN

        fun fromFileName(name: String?): DocumentType {
            if (name.isNullOrBlank()) return UNKNOWN
            val dot = name.lastIndexOf('.')
            if (dot < 0 || dot == name.length - 1) return UNKNOWN
            return fromExtension(name.substring(dot + 1))
        }

        fun fromMime(mime: String?): DocumentType =
            byMime[mime?.substringBefore(';')?.trim()?.lowercase()] ?: UNKNOWN

        /**
         * File name wins over MIME type, because many apps (WhatsApp, Telegram, Downloads)
         * send `.md` and `.tex` files as `text/plain` or `application/octet-stream`.
         */
        fun resolve(fileName: String?, mime: String?): DocumentType {
            val fromName = fromFileName(fileName)
            if (fromName != UNKNOWN) return fromName
            return fromMime(mime)
        }
    }
}

@Serializable
data class Document(
    val uri: String,
    val displayName: String,
    val type: DocumentType,
    val lastOpenedAt: Long,
    val sizeBytes: Long? = null,
)
