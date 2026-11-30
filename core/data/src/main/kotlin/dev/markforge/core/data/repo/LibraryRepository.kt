package dev.markforge.core.data.repo

import dev.markforge.core.data.util.PathSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext
import java.io.File

/** The app's own Markdown library inside filesDir/library. */
class LibraryRepository(filesDir: File) {
    val root: File = File(filesDir, "library")
    private val version = MutableStateFlow(0)

    /** Saved notes, newest first; re-emits after every save or delete. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun observeFiles(): Flow<List<File>> = version.mapLatest { list() }

    suspend fun saveMarkdown(title: String, content: String): File = withContext(Dispatchers.IO) {
        root.mkdirs()
        val name = PathSanitizer.ensureExtension(PathSanitizer.sanitizeFileName(title, "pasted-note"), "md")
        PathSanitizer.uniqueFile(root, name).also {
            it.writeText(content, Charsets.UTF_8)
            version.value++
        }
    }

    suspend fun list(): List<File> = withContext(Dispatchers.IO) {
        root.listFiles { f -> f.isFile }?.sortedByDescending { it.lastModified() }.orEmpty()
    }

    suspend fun delete(file: File): Boolean = withContext(Dispatchers.IO) {
        (PathSanitizer.resolveInside(root, file.name)?.takeIf { it.exists() }?.delete() ?: false).also { version.value++ }
    }
}
