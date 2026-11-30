package dev.markforge.feature.markdown

import dev.markforge.feature.markdown.paste.PasteAction
import dev.markforge.feature.markdown.paste.PasteDraftStore
import dev.markforge.feature.markdown.paste.PasteReducer
import dev.markforge.feature.markdown.paste.PasteState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PasteStateTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun reduce(s: PasteState, vararg a: PasteAction) = a.fold(s) { acc, x -> PasteReducer.reduce(acc, x) }

    @Test fun emptyBoxCannotPreviewOrSave() {
        val s = PasteState()
        assertFalse(s.canPreview)
        assertFalse(s.canSave)
        assertTrue(s.isTemporary)
        assertFalse(reduce(s, PasteAction.TextChanged("   \n")).canPreview)
    }

    @Test fun pasteIntoEmptyReplacesPasteIntoTextAppends() {
        val a = reduce(PasteState(), PasteAction.Pasted("# One"))
        assertEquals("# One", a.text)
        val b = reduce(a, PasteAction.Pasted("# Two"))
        assertEquals("# One\n\n# Two", b.text)
    }

    @Test fun emptyClipboardExplains() {
        val s = reduce(PasteState(text = "keep"), PasteAction.Pasted(null))
        assertEquals("keep", s.text)
        assertEquals("The clipboard has no text to paste.", s.message)
        assertNull(reduce(s, PasteAction.MessageShown).message)
    }

    @Test fun temporaryThenSavedThenEditedIsDirty() {
        val tmpRead = reduce(PasteState(), PasteAction.Pasted("\$x\$"))
        assertTrue(tmpRead.isTemporary && tmpRead.canSave)

        val saved = reduce(tmpRead, PasteAction.Saved("note.md"))
        assertFalse(saved.isTemporary)
        assertFalse(saved.canSave)
        assertFalse(saved.dirty)
        assertEquals("Saved to Library as note.md", saved.message)

        val edited = reduce(saved, PasteAction.TextChanged("\$y\$"))
        assertTrue(edited.dirty && edited.canSave)
        assertEquals("note.md", edited.savedName)

        val unchanged = reduce(saved, PasteAction.TextChanged("\$x\$"))
        assertFalse(unchanged.dirty)
    }

    @Test fun clearResetsEverything() {
        val s = reduce(PasteState(), PasteAction.Pasted("a"), PasteAction.Saved("a.md"), PasteAction.Clear)
        assertEquals(PasteState(), s)
    }

    @Test fun hugePasteIsCapped() {
        val s = reduce(PasteState(), PasteAction.Pasted("x".repeat(PasteReducer.MAX_CHARS + 10)))
        assertEquals(PasteReducer.MAX_CHARS, s.text.length)
    }

    @Test fun draftSurvivesRestartAndClearDeletesIt() = runBlocking {
        val store = PasteDraftStore(tmp.root)
        store.set("draft ক")
        store.persist("draft ক")
        assertEquals("draft ক", PasteDraftStore(tmp.root).draft.value)
        store.clear()
        assertEquals("", store.draft.value)
        assertFalse(File(tmp.root, "paste/draft.md").exists())
        assertEquals("", PasteDraftStore(tmp.root).draft.value)
    }
}
