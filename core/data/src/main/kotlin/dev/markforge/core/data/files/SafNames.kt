package dev.markforge.core.data.files

import java.net.URLDecoder

/**
 * Best-effort display names from URI strings, used when a provider does not
 * report OpenableColumns.DISPLAY_NAME (some messaging apps omit it).
 */
object SafNames {
    fun fromUriString(uri: String): String? {
        val path = uri.substringBefore('?').substringBefore('#')
        val last = path.trimEnd('/').substringAfterLast('/')
        if (last.isEmpty()) return null
        val decoded = runCatching { URLDecoder.decode(last.replace("+", "%2B"), "UTF-8") }.getOrDefault(last)
        // DocumentsProvider ids look like "primary:Download/notes.md"
        val name = decoded.substringAfterLast('/').substringAfterLast(':')
        return name.ifBlank { null }
    }

    fun isContentOrFile(uri: String): Boolean =
        uri.startsWith("content://") || uri.startsWith("file://")
}
