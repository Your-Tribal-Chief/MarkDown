package dev.markforge.feature.latex.project

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.IOException
import java.io.InputStream

/** A folder picked with the system folder picker (ACTION_OPEN_DOCUMENT_TREE). */
class DocumentTreeNode(private val context: Context, private val doc: DocumentFile) : ImportNode {
    override val name: String get() = doc.name ?: "folder"
    override val isDirectory: Boolean get() = doc.isDirectory
    override val length: Long get() = doc.length()
    override fun children(): List<ImportNode> = doc.listFiles().sortedBy { it.name.orEmpty() }.map { DocumentTreeNode(context, it) }
    override fun open(): InputStream = context.contentResolver.openInputStream(doc.uri) ?: throw IOException("Couldn't read $name")

    companion object {
        fun fromTree(context: Context, treeUri: Uri): DocumentTreeNode {
            val root = DocumentFile.fromTreeUri(context, treeUri) ?: throw IOException("Couldn't open that folder.")
            if (!root.isDirectory) throw IOException("Pick a folder.")
            return DocumentTreeNode(context, root)
        }
    }
}

/** Android side of .zip import (picking, naming, opening). */
object ZipSupport {
    /**
     * Android 14+ makes ZipInputStream throw on an entry named "../x" or "/x" before MarkForge sees
     * it, which would abort the whole import. ZipImporter checks every path itself (and skips such
     * entries), so the platform's check is turned off for this app.
     */
    fun useOwnPathChecks() {
        if (android.os.Build.VERSION.SDK_INT >= 34) dalvik.system.ZipPathValidator.clearCallback()
    }

    fun opener(context: Context, uri: Uri): () -> InputStream = {
        context.contentResolver.openInputStream(uri) ?: throw IOException("Couldn't read that file.")
    }

    fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

    /** MIME types a .zip can arrive with from different file managers and download apps. */
    val ZIP_TYPES = arrayOf("application/zip", "application/x-zip-compressed", "application/x-zip", "multipart/x-zip", "application/octet-stream")
}
