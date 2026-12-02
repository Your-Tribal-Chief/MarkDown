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
