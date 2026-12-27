package dev.markforge.feature.latex.project

import dev.markforge.core.data.util.PathSanitizer
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.charset.Charset
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/**
 * Unpacks a .zip (an Overleaf "Download Source" zip, a GitHub archive, a zip made on a computer)
 * safely: entries can't land outside the destination ("zip slip"), version-control folders,
 * macOS litter and hidden files are left out, names are sanitized, and the same size limits as
 * folder import stop a zip bomb from filling the phone.
 */
object ZipImporter {
    /** Stops pathological archives (millions of tiny or empty entries). */
    const val MAX_ENTRIES = 50_000

    private class Budget {
        var files = 0
        var folders = 0
        var bytes = 0L
        var entries = 0
        val skipped = ArrayList<String>()
    }

    /**
     * Extracts the zip from [open] into [dest] (created if needed; files already there are kept
     * and the zip's copy is skipped). [open] may be called twice: names that aren't UTF-8 (zips
     * from old Windows tools) are read again with the legacy code page.
     */
    fun extract(open: () -> InputStream, dest: File): ImportStats {
        dest.mkdirs()
        return try {
            extractWith(open, dest, Charsets.UTF_8)
        } catch (e: IllegalArgumentException) {
            // ZipInputStream throws "MALFORMED" for a name that isn't valid UTF-8.
            extractWith(open, dest, legacyCharset())
        }
    }

    private fun legacyCharset(): Charset = runCatching { Charset.forName("IBM437") }.getOrDefault(Charsets.ISO_8859_1)

    private fun extractWith(open: () -> InputStream, dest: File, charset: Charset): ImportStats {
        val b = Budget()
        val written = ArrayList<File>()
        try {
            open().use { raw ->
                val zip = ZipInputStream(raw.buffered(), charset)
                var sawEntry = false
                while (true) {
                    val entry = try {
                        zip.nextEntry
                    } catch (e: ZipException) {
                        if (!sawEntry) throw IOException("That isn't a .zip file MarkForge can read (${e.message}).")
                        throw IOException("The .zip file is damaged (${e.message}).")
                    } ?: break
                    sawEntry = true
                    if (++b.entries > MAX_ENTRIES) {
                        b.skipped += "the rest (more than $MAX_ENTRIES entries)"
                        break
                    }
                    handleEntry(zip, entry.name, entry.isDirectory, dest, b, written)
                    zip.closeEntry()
                }
                if (!sawEntry) throw IOException("That .zip file is empty or isn't a .zip file.")
            }
        } catch (e: IllegalArgumentException) {
            // Undo this attempt before retrying with another code page.
            written.asReversed().forEach { it.delete() }
            throw e
        }
        return ImportStats(b.files, b.folders, b.bytes, b.skipped)
    }

    private fun handleEntry(zip: InputStream, rawName: String, isDir: Boolean, dest: File, b: Budget, written: MutableList<File>) {
        val parts = rawName.replace('\\', '/').split('/').filter { it.isNotBlank() && it != "." }
        if (parts.isEmpty()) return
        if (parts.any { it == ".." } || rawName.startsWith("/")) {
            b.skipped += "$rawName (unsafe path)"
            return
        }
        // Folders that never matter for LaTeX, and hidden/system files at any depth.
        val dirParts = if (isDir) parts else parts.dropLast(1)
        dirParts.firstOrNull { it in FolderImporter.SKIP_DIRS }?.let { skipDir ->
            val prefix = parts.subList(0, parts.indexOf(skipDir) + 1).joinToString("/") + "/"
            if (b.skipped.none { it.startsWith(prefix) }) b.skipped += "$prefix (not needed for LaTeX)"
            return
        }
        if (parts.any { it.startsWith(".") } || parts.last() in JUNK_FILES) return
        val rel = parts.joinToString("/") { PathSanitizer.sanitizeFileName(it) }
        val target = PathSanitizer.resolveInside(dest, rel)
        if (target == null || target == dest.canonicalFile) {
            b.skipped += "$rawName (unsafe path)"
            return
        }
        if (isDir) {
            if (!target.isDirectory) {
                if (!target.mkdirs()) throw IOException("Couldn't create folder $rel")
                written += target
                b.folders++
            }
            return
        }
        when {
            target.exists() -> { b.skipped += "$rel (already exists)"; return }
            b.files >= FolderImporter.MAX_FILES -> { b.skipped += "$rel (more than ${FolderImporter.MAX_FILES} files)"; return }
        }
        target.parentFile?.let { parent ->
            if (!parent.isDirectory) {
                if (!parent.mkdirs()) throw IOException("Couldn't create folder for $rel")
                written += parent
            }
        }
        // The size in the zip's header can lie, so count what is actually decompressed.
        val tmp = File(target.parentFile, ".${target.name}.part")
        var size = 0L
        var tooBig: String? = null
        tmp.outputStream().use { out ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = zip.read(buf)
                if (n < 0) break
                size += n
                if (size > FolderImporter.MAX_FILE_BYTES) { tooBig = "larger than ${FolderImporter.MAX_FILE_BYTES / (1024 * 1024)} MB"; break }
                if (b.bytes + size > FolderImporter.MAX_TOTAL_BYTES) { tooBig = "the zip unpacks to over ${FolderImporter.MAX_TOTAL_BYTES / (1024 * 1024)} MB"; break }
                out.write(buf, 0, n)
            }
        }
        if (tooBig != null) {
            tmp.delete()
            b.skipped += "$rel ($tooBig)"
            return
        }
        if (!tmp.renameTo(target)) {
            tmp.delete()
            throw IOException("Couldn't write $rel")
        }
        written += target
        b.files++
        b.bytes += size
    }

    private val JUNK_FILES = setOf("Thumbs.db", "desktop.ini", "Icon\r")

    /**
     * If [dir] holds exactly one folder and nothing else (a zip of a folder, e.g. "thesis/…" or a
     * GitHub "repo-main/…" archive), returns that folder, so the project gets its contents.
     */
    fun singleTopFolder(dir: File): File? {
        val children = dir.listFiles()?.filter { !it.name.startsWith(".") }.orEmpty()
        return children.singleOrNull()?.takeIf { it.isDirectory }
    }

    /** "Thesis.zip" -> "Thesis", "paper (1).zip" -> "paper (1)". */
    fun projectNameFor(zipFileName: String): String =
        zipFileName.substringAfterLast('/').let { if (it.lowercase().endsWith(".zip")) it.dropLast(4) else it }.trim().ifEmpty { "Imported project" }
}
