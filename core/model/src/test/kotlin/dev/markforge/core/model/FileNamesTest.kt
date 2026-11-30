package dev.markforge.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FileNamesTest {
    @Test fun stripsSeparatorsAndTraversal() {
        assertEquals("_.._etc_passwd", FileNames.sanitize("/../etc/passwd"))
        assertEquals("a_b_c", FileNames.sanitize("a\\b:c"))
    }

    @Test fun keepsBanglaAndCollapsesWhitespace() {
        assertEquals("গণিত অ্যাসাইনমেন্ট", FileNames.sanitize("  গণিত   অ্যাসাইনমেন্ট  "))
    }

    @Test fun emptyHiddenAndReservedFallBack() {
        assertEquals("untitled", FileNames.sanitize("   "))
        assertEquals("untitled", FileNames.sanitize("..."))
        assertEquals("untitled", FileNames.sanitize("CON"))
        assertEquals("untitled", FileNames.sanitize("nul.txt"))
        assertEquals("env", FileNames.sanitize(".env"))
    }

    @Test fun capsLength() {
        assertEquals(FileNames.MAX_LENGTH, FileNames.sanitize("x".repeat(500)).length)
    }

    @Test fun addsExtensionOnlyOnce() {
        assertEquals("notes.md", FileNames.withExtension("notes", "md"))
        assertEquals("notes.MD", FileNames.withExtension("notes.MD", ".md"))
    }

    @Test fun relativePathsCannotEscape() {
        assertEquals("sections/intro.tex", FileNames.safeRelativePath("./sections//intro.tex"))
        assertEquals("images/fig 1.png", FileNames.safeRelativePath("images\\fig 1.png"))
        assertNull(FileNames.safeRelativePath("../secret.tex"))
        assertNull(FileNames.safeRelativePath("a/../../b"))
        assertNull(FileNames.safeRelativePath(""))
    }
}
