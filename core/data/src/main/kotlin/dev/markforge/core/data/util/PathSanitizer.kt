package dev.markforge.core.data.util

import dev.markforge.core.model.DocumentType
import java.io.File

/** File-name hygiene for anything the user names (Bangla and other scripts are kept intact). */
object PathSanitizer {
    private val illegal = Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]")
    private val spaces = Regex("\\s+")
    const val MAX_NAME_LENGTH = 120

    fun sanitizeFileName(raw: String, fallback: String = "untitled"): String {
        var name = raw.replace(illegal, "_").replace(spaces, " ").trim().trim('.').trim()
        if (name.isEmpty() || name.all { it == '_' }) name = fallback
        if (name.length > MAX_NAME_LENGTH) {
            val ext = DocumentType.extensionOf(name)
            name = if (ext != null && ext.length < 10) {
                name.substring(0, MAX_NAME_LENGTH - ext.length - 1).trimEnd() + "." + ext
            } else {
                name.substring(0, MAX_NAME_LENGTH).trimEnd()
            }
        }
        return name
    }

    fun ensureExtension(name: String, extension: String): String =
        if (DocumentType.extensionOf(name) == extension.lowercase()) name else "$name.$extension"

    /** Resolves [relative] under [root]; returns null if it would escape (e.g. `../../etc`). */
    fun resolveInside(root: File, relative: String): File? {
        val base = root.canonicalFile
        val target = File(base, relative.replace('\\', '/').trimStart('/')).canonicalFile
        return if (target == base || target.path.startsWith(base.path + File.separator)) target else null
    }

    /** `name.md`, then `name (2).md`, `name (3).md`, … */
    fun uniqueFile(dir: File, fileName: String): File {
        val first = File(dir, fileName)
        if (!first.exists()) return first
        val ext = DocumentType.extensionOf(fileName)
        val stem = if (ext != null) fileName.dropLast(ext.length + 1) else fileName
        var i = 2
        while (true) {
            val candidate = File(dir, if (ext != null) "$stem ($i).$ext" else "$stem ($i)")
            if (!candidate.exists()) return candidate
            i++
        }
    }
}
