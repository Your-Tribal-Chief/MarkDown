package dev.markforge.core.data.files

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import dev.markforge.core.model.Document
import dev.markforge.core.model.DocumentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** Reads and writes user files through the Storage Access Framework. */
class FileRepository(private val context: Context) {
    private val resolver: ContentResolver get() = context.contentResolver

    data class Meta(val displayName: String, val sizeBytes: Long?, val mime: String?)

    fun meta(uri: Uri): Meta {
        var name: String? = null
        var size: Long? = null
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) {
                        val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val s = c.getColumnIndex(OpenableColumns.SIZE)
                        if (n >= 0 && !c.isNull(n)) name = c.getString(n)
                        if (s >= 0 && !c.isNull(s)) size = c.getLong(s)
                    }
                }
        }
        val mime = runCatching { resolver.getType(uri) }.getOrNull()
        return Meta(name ?: SafNames.fromUriString(uri.toString()) ?: "Untitled", size, mime)
    }

    fun describe(uri: Uri, now: Long = System.currentTimeMillis()): Document {
        val m = meta(uri)
        return Document(
            uri = uri.toString(),
            displayName = m.displayName,
            type = DocumentType.resolve(m.displayName, m.mime),
            lastOpenedAt = now,
            sizeBytes = m.sizeBytes,
        )
    }

    /** Keeps access to a picked file across restarts so it can appear in Recents. */
    fun persistAccess(uri: Uri) {
        runCatching {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    suspend fun readText(uri: Uri, maxBytes: Int = MAX_TEXT_BYTES): String = withContext(Dispatchers.IO) {
        val bytes = resolver.openInputStream(uri)?.use { input ->
            val data = input.readBytes()
            if (data.size > maxBytes) throw IOException("File is larger than ${maxBytes / (1024 * 1024)} MB")
            data
        } ?: throw IOException("Can't open this file. It may have been moved or deleted.")
        TextDecoding.decode(bytes)
    }

    suspend fun writeText(uri: Uri, text: String) = withContext(Dispatchers.IO) {
        resolver.openOutputStream(uri, "wt")?.use { it.write(TextDecoding.encode(text)) }
            ?: throw IOException("Can't write to this location.")
    }

    companion object {
        const val MAX_TEXT_BYTES = 20 * 1024 * 1024
    }
}
