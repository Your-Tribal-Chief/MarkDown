package dev.markforge.feature.latex.project

import dev.markforge.core.data.util.PathSanitizer
import java.io.File
import java.io.IOException
import java.io.InputStream

/** One entry of a folder being imported (a SAF document tree on the phone, a java.io.File in tests). */
interface ImportNode {
    val name: String
    val isDirectory: Boolean
    val length: Long
    fun children(): List<ImportNode>
    fun open(): InputStream
}

class FileImportNode(private val file: File) : ImportNode {
    override val name: String get() = file.name
    override val isDirectory: Boolean get() = file.isDirectory
    override val length: Long get() = file.length()
    override fun children(): List<ImportNode> = file.listFiles()?.sortedBy { it.name }?.map(::FileImportNode).orEmpty()
    override fun open(): InputStream = file.inputStream()
}

data class ImportStats(
    val files: Int = 0,
    val folders: Int = 0,
    val bytes: Long = 0,
    /** Entries left out, with the reason (shown to the user). */
    val skipped: List<String> = emptyList(),
) {
    fun summary(): String = buildString {
        append("$files ${if (files == 1) "file" else "files"}")
        if (folders > 0) append(" in ${folders + 1} folders")
        if (skipped.isNotEmpty()) append(", ${skipped.size} skipped")
    }
}

/**
 * Copies a folder tree into a project. Version-control and editor folders, macOS litter and hidden
 * files are skipped, names are sanitized, and size limits stop a mistaken pick of e.g. the whole
 * Download folder from filling the phone.
 */
object FolderImporter {
    const val MAX_FILE_BYTES = 100L * 1024 * 1024
    const val MAX_TOTAL_BYTES = 300L * 1024 * 1024
    const val MAX_FILES = 5_000

    val SKIP_DIRS = setOf(".git", ".svn", ".hg", "__MACOSX", "node_modules", ".idea", ".vscode", ".Trash", "__pycache__")

    private class Budget {
        var files = 0
        var folders = 0
        var bytes = 0L
        val skipped = ArrayList<String>()
    }

    /** Copies the *contents* of [source] into [dest] (which is created). */
    fun copyContents(source: ImportNode, dest: File): ImportStats {
        require(source.isDirectory) { "Pick a folder." }
        dest.mkdirs()
        val b = Budget()
        copyChildren(source, dest, "", b)
        return ImportStats(b.files, b.folders, b.bytes, b.skipped)
    }

    /** Copies [source] as a new sub-folder of [parent] ("name", or "name (2)" if taken). Returns its folder. */
    fun copyAsSubfolder(source: ImportNode, parent: File): Pair<File, ImportStats> {
        val target = PathSanitizer.uniqueFile(parent, PathSanitizer.sanitizeFileName(source.name, "folder"))
        return target to copyContents(source, target)
    }

    private fun copyChildren(dir: ImportNode, dest: File, rel: String, b: Budget) {
        for (child in dir.children()) {
            val raw = child.name
            val path = if (rel.isEmpty()) raw else "$rel/$raw"
            when {
                raw.isBlank() -> continue
                child.isDirectory && raw in SKIP_DIRS -> { b.skipped += "$path/ (not needed for LaTeX)"; continue }
                raw.startsWith(".") || raw.startsWith("._") || raw == "Thumbs.db" || raw == "desktop.ini" -> continue
            }
            val name = PathSanitizer.sanitizeFileName(raw)
            val target = File(dest, name)
            if (child.isDirectory) {
                if (!target.isDirectory && !target.mkdirs()) throw IOException("Couldn't create folder $path")
                b.folders++
                copyChildren(child, target, path, b)
                continue
            }
            val size = child.length
            when {
                b.files >= MAX_FILES -> { b.skipped += "$path (more than $MAX_FILES files)"; continue }
                size > MAX_FILE_BYTES -> { b.skipped += "$path (larger than ${MAX_FILE_BYTES / (1024 * 1024)} MB)"; continue }
                b.bytes + size > MAX_TOTAL_BYTES -> { b.skipped += "$path (folder is over ${MAX_TOTAL_BYTES / (1024 * 1024)} MB)"; continue }
            }
            val tmp = File(dest, ".$name.part")
            val copied = child.open().use { input -> tmp.outputStream().use { input.copyTo(it) } }
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.delete()
                throw IOException("Couldn't write $path")
            }
            b.files++
            b.bytes += copied
        }
    }
}
