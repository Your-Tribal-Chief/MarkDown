package dev.markforge.core.data.repo

import dev.markforge.core.data.util.PathSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** The app's own Markdown library inside filesDir/library. */
class LibraryRepository(filesDir: File) {
    val root: File = File(filesDir, "library")

    suspend fun saveMarkdown(title: String, content: String): File = withContext(Dispatchers.IO) {
        root.mkdirs()
        val name = PathSanitizer.ensureExtension(PathSanitizer.sanitizeFileName(title, "pasted-note"), "md")
        PathSanitizer.uniqueFile(root, name).also { it.writeText(content, Charsets.UTF_8) }
    }

    suspend fun list(): List<File> = withContext(Dispatchers.IO) {
        root.listFiles { f -> f.isFile }?.sortedByDescending { it.lastModified() }.orEmpty()
    }

    suspend fun delete(file: File): Boolean = withContext(Dispatchers.IO) {
        PathSanitizer.resolveInside(root, file.name)?.takeIf { it.exists() }?.delete() ?: false
    }
}
