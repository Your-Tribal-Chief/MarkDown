package dev.markforge.core.data

import dev.markforge.core.data.util.PathSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PathSanitizerTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun stripsIllegalCharactersAndTraversal() {
        assertEquals("a_b_c_.md", PathSanitizer.sanitizeFileName("a/b\\c:.md"))
        assertEquals("etc_passwd", PathSanitizer.sanitizeFileName("../etc/passwd").trimStart('_'))
        assertEquals("untitled", PathSanitizer.sanitizeFileName("   ...  "))
        assertEquals("untitled", PathSanitizer.sanitizeFileName("///"))
    }

    @Test fun keepsUnicodeScripts() {
        assertEquals("গণিত নোট.md", PathSanitizer.sanitizeFileName("  গণিত   নোট.md "))
    }

    @Test fun longNamesKeepTheirExtension() {
        val n = PathSanitizer.sanitizeFileName("x".repeat(300) + ".md")
        assertEquals(PathSanitizer.MAX_NAME_LENGTH, n.length)
        assertTrue(n.endsWith(".md"))
    }

    @Test fun ensureExtension() {
        assertEquals("note.md", PathSanitizer.ensureExtension("note", "md"))
        assertEquals("note.MD", PathSanitizer.ensureExtension("note.MD", "md"))
        assertEquals("note.txt.md", PathSanitizer.ensureExtension("note.txt", "md"))
    }

    @Test fun resolveInsideBlocksEscapes() {
        val root = tmp.newFolder("proj")
        assertNotNull(PathSanitizer.resolveInside(root, "images/fig.png"))
        assertNotNull(PathSanitizer.resolveInside(root, "/sections/intro.tex"))
        assertNull(PathSanitizer.resolveInside(root, "../outside.tex"))
        assertNull(PathSanitizer.resolveInside(root, "images/../../x"))
        assertNull(PathSanitizer.resolveInside(root, "..\\..\\x"))
    }

    @Test fun uniqueFileAddsCounter() {
        val dir = tmp.newFolder("lib")
        File(dir, "a.md").writeText("1")
        File(dir, "a (2).md").writeText("2")
        assertEquals("a (3).md", PathSanitizer.uniqueFile(dir, "a.md").name)
        assertEquals("b.md", PathSanitizer.uniqueFile(dir, "b.md").name)
    }
}
