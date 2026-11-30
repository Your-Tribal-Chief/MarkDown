package dev.markforge.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.markforge.core.data.db.MarkForgeDatabase
import dev.markforge.core.data.repo.BookmarkRepository
import dev.markforge.core.data.repo.CustomThemeRepository
import dev.markforge.core.data.repo.RecentFilesRepository
import dev.markforge.core.model.DocumentRef
import dev.markforge.core.model.DocumentType
import dev.markforge.core.model.ReaderThemePresets
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DatabaseTest {
    private lateinit var db: MarkForgeDatabase
    private var now = 1_000L

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), MarkForgeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After fun tearDown() = db.close()

    @Test fun recentsAreNewestFirstDedupedAndTrimmed() = runTest {
        val repo = RecentFilesRepository(db.recentFiles()) { now++ }
        repo.recordOpened(DocumentRef("content://a", "a.md", DocumentType.MARKDOWN))
        repo.recordOpened(DocumentRef("content://b", "b.pdf", DocumentType.PDF))
        repo.recordOpened(DocumentRef("content://a", "a.md", DocumentType.MARKDOWN))
        val list = repo.observeRecent().first()
        assertEquals(listOf("content://a", "content://b"), list.map { it.uri })
        assertEquals(DocumentType.PDF, list[1].type)

        repeat(RecentFilesRepository.MAX_RECENTS + 10) {
            repo.recordOpened(DocumentRef("content://n$it", "n$it.md", DocumentType.MARKDOWN))
        }
        assertEquals(RecentFilesRepository.MAX_RECENTS, db.recentFiles().count())
    }

    @Test fun bookmarksPerDocument() = runTest {
        val repo = BookmarkRepository(db.bookmarks()) { now++ }
        val id = repo.add("content://a", "  ", page = 3)
        repo.add("content://b", "Other")
        val list = repo.observe("content://a").first()
        assertEquals(1, list.size)
        assertEquals("Bookmark", list[0].label)
        assertEquals(3, list[0].page)
        repo.remove(id)
        assertEquals(0, repo.observe("content://a").first().size)
    }

    @Test fun customThemesForkPresetsAndRoundTrip() = runTest {
        val repo = CustomThemeRepository(db.customThemes()) { now++ }
        val forked = repo.save(ReaderThemePresets.Dracula.copy(name = "My Dracula"))
        assertNotEquals(ReaderThemePresets.Dracula.id, forked.id)
        assertFalse(forked.builtIn)

        val all = repo.observeAll().first()
        assertEquals(ReaderThemePresets.all.size + 1, all.size)
        assertEquals(forked, repo.find(forked.id))
        assertNotNull(repo.find(ReaderThemePresets.Nord.id))

        repo.delete(ReaderThemePresets.Nord.id) // presets can't be deleted
        repo.delete(forked.id)
        assertEquals(ReaderThemePresets.all.size, repo.observeAll().first().size)
    }
}
