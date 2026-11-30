package dev.markforge.core.data.repo

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import dev.markforge.core.data.util.SafUris
import dev.markforge.core.model.DocumentRef
import dev.markforge.core.model.DocumentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** Reads and writes documents through the Storage Access Framework. */
class SafFileRepository(private val resolver: ContentResolver) {

    suspend fun describe(uri: Uri): DocumentRef = withContext(Dispatchers.IO) {
        var name: String? = null
        var size: Long? = null
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) {
                        val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val si = c.getColumnIndex(OpenableColumns.SIZE)
                        if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni)
                        if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                    }
                }
        }
        val display = name ?: SafUris.displayNameFallback(uri.toString())
        val mime = runCatching { resolver.getType(uri) }.getOrNull()
        DocumentRef(uri.toString(), display, DocumentType.resolve(mime, display), size)
    }

    /** Reads UTF-8 text, dropping a byte-order mark. Refuses files above [maxBytes]. */
    suspend fun readText(uri: Uri, maxBytes: Long = MAX_TEXT_BYTES): String = withContext(Dispatchers.IO) {
        val bytes = resolver.openInputStream(uri)?.use { input ->
            val buffer = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(chunk)
                if (n < 0) break
                total += n
                if (total > maxBytes) throw IOException("File is larger than ${maxBytes / (1024 * 1024)} MB")
                buffer.write(chunk, 0, n)
            }
            buffer.toByteArray()
        } ?: throw IOException("Could not open $uri")
        decodeUtf8(bytes)
    }

    suspend fun writeText(uri: Uri, text: String) = withContext(Dispatchers.IO) {
        resolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            ?: throw IOException("Could not write $uri")
    }

    fun takeReadPermission(uri: Uri): Boolean = runCatching {
        resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        true
    }.getOrDefault(false)

    companion object {
        const val MAX_TEXT_BYTES = 20L * 1024 * 1024

        fun decodeUtf8(bytes: ByteArray): String {
            val hasBom = bytes.size >= 3 &&
                bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
            return if (hasBom) String(bytes, 3, bytes.size - 3, Charsets.UTF_8) else String(bytes, Charsets.UTF_8)
        }
    }
}
