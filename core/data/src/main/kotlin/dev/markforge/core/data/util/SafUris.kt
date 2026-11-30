package dev.markforge.core.data.util

import java.net.URLDecoder

/** Helpers for content:// and file:// URIs that don't need an Android Context. */
object SafUris {
    fun isContentUri(uri: String) = uri.startsWith("content://")
    fun isFileUri(uri: String) = uri.startsWith("file://")

    fun percentDecode(s: String): String =
        runCatching { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") }.getOrDefault(s)

    /**
     * Best-effort display name when the provider gives none, e.g.
     * `content://com.android.externalstorage.documents/document/primary%3ADownload%2Fnotes.md` → `notes.md`.
     */
    fun displayNameFallback(uri: String): String {
        val path = uri.substringBefore('?').substringBefore('#')
        val lastSegment = path.trimEnd('/').substringAfterLast('/')
        val decoded = percentDecode(lastSegment)
        val name = decoded.substringAfterLast(':').substringAfterLast('/')
        return name.ifBlank { "document" }
    }
}
