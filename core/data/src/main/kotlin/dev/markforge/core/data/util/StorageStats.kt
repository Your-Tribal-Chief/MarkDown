package dev.markforge.core.data.util

import java.io.File

/** Disk usage helpers for the Storage section in Settings. */
object StorageStats {
    fun sizeOf(file: File): Long = when {
        !file.exists() -> 0L
        file.isFile -> file.length()
        else -> file.listFiles()?.sumOf { sizeOf(it) } ?: 0L
    }

    fun countFiles(dir: File): Int = dir.listFiles()?.sumOf { if (it.isDirectory) countFiles(it) else 1 } ?: 0

    /** Deletes everything in [dir] except the top-level entries named in [keep]. Returns bytes freed. */
    fun clear(dir: File, keep: Set<String> = emptySet()): Long {
        var freed = 0L
        dir.listFiles()?.forEach { child ->
            if (child.name in keep) return@forEach
            val size = sizeOf(child)
            if (child.deleteRecursively()) freed += size
        }
        return freed
    }

    /** Deletes files with any of [extensions] anywhere under [dir]. Returns how many were removed. */
    fun deleteByExtension(dir: File, extensions: Set<String>): Int =
        dir.walkTopDown().filter { it.isFile && it.extension.lowercase() in extensions }.count { it.delete() }

    fun format(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(java.util.Locale.ROOT, bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(java.util.Locale.ROOT, bytes / (1024.0 * 1024))
        else -> "%.2f GB".format(java.util.Locale.ROOT, bytes / (1024.0 * 1024 * 1024))
    }
}
