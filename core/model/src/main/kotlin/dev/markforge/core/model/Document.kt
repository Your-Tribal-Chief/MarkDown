package dev.markforge.core.model

/** A file the user opened, as shown in the library and recent list. */
data class DocumentRef(
    val uri: String,
    val displayName: String,
    val type: DocumentType,
    val sizeBytes: Long? = null,
    val lastOpenedEpochMs: Long = 0L,
)

/** A position the user bookmarked inside a document (page for PDFs, heading anchor for Markdown). */
data class Bookmark(
    val id: Long = 0L,
    val documentUri: String,
    val label: String,
    val anchor: String? = null,
    val page: Int? = null,
    val createdEpochMs: Long = 0L,
)
