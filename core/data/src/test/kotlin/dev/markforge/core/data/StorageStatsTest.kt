package dev.markforge.core.data

import dev.markforge.core.data.util.StorageStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StorageStatsTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun sizesAndSelectiveClear() {
        val cache = tmp.newFolder("cache")
        File(cache, "paste").mkdirs()
        File(cache, "paste/draft.md").writeText("12345")
        File(cache, "thumbs").mkdirs()
        File(cache, "thumbs/a.png").writeBytes(ByteArray(100))
        File(cache, "x.tmp").writeBytes(ByteArray(10))
        assertEquals(115, StorageStats.sizeOf(cache))
        assertEquals(3, StorageStats.countFiles(cache))

        assertEquals(110, StorageStats.clear(cache, keep = setOf("paste")))
        assertTrue(File(cache, "paste/draft.md").exists())
        assertFalse(File(cache, "thumbs").exists())
        assertEquals(0, StorageStats.sizeOf(File(tmp.root, "missing")))
    }

    @Test fun deleteByExtensionIsRecursive() {
        val root = tmp.newFolder("projects")
        File(root, "a/sub").mkdirs()
        File(root, "a/main.tex").writeText("x")
        File(root, "a/main.aux").writeText("x")
        File(root, "a/sub/ch.log").writeText("x")
        assertEquals(2, StorageStats.deleteByExtension(root, setOf("aux", "log")))
        assertTrue(File(root, "a/main.tex").exists())
    }

    @Test fun humanReadable() {
        assertEquals("512 B", StorageStats.format(512))
        assertEquals("1.5 KB", StorageStats.format(1536))
        assertEquals("2.0 MB", StorageStats.format(2L * 1024 * 1024))
    }
}
