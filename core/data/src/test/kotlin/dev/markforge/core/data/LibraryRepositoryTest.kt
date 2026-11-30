package dev.markforge.core.data

import dev.markforge.core.data.repo.LibraryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LibraryRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun savesSanitizedUniqueMarkdownFiles() = runTest {
        val repo = LibraryRepository(tmp.root)
        val a = repo.saveMarkdown("Claude: answer?", "# A")
        val b = repo.saveMarkdown("Claude: answer?", "# B")
        assertEquals("Claude_ answer_.md", a.name)
        assertEquals("Claude_ answer_ (2).md", b.name)
        assertEquals("# B", b.readText())
        assertEquals(2, repo.list().size)
        assertTrue(repo.delete(a))
        assertEquals(1, repo.list().size)
        assertEquals(listOf(b.name), repo.observeFiles().first().map { it.name })
    }
}
