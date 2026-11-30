package dev.markforge.app

import dev.markforge.app.intent.IncomingAction
import dev.markforge.app.intent.IntentRouter
import dev.markforge.core.model.DocumentType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IntentRouterTest {
    private val uri = "content://com.whatsapp.provider.media/item/123"

    @Test fun viewMarkdownFromWhatsAppSentAsOctetStream() {
        val a = IntentRouter.route(IntentRouter.ACTION_VIEW, uri, null, "application/octet-stream", "notes.md", null)
        assertEquals(IncomingAction.OpenDocument(uri, DocumentType.MARKDOWN), a)
    }

    @Test fun viewPdfByMimeWhenNameMissing() {
        val a = IntentRouter.route(IntentRouter.ACTION_VIEW, uri, null, "application/pdf", null, null)
        assertEquals(IncomingAction.OpenDocument(uri, DocumentType.PDF), a)
    }

    @Test fun viewTexFile() {
        val a = IntentRouter.route(IntentRouter.ACTION_VIEW, uri, null, "text/plain", "hw1.tex", null)
        assertEquals(IncomingAction.OpenDocument(uri, DocumentType.LATEX), a)
    }

    @Test fun sharedTextGoesToPaste() {
        val md = "# Answer\n\\[ x^2 \\]"
        val a = IntentRouter.route(IntentRouter.ACTION_SEND, null, null, "text/plain", null, md)
        assertEquals(IncomingAction.PasteText(md), a)
    }

    @Test fun sharedStreamWinsOverText() {
        val a = IntentRouter.route(IntentRouter.ACTION_SEND, null, uri, "text/markdown", "a.md", "caption")
        assertEquals(IncomingAction.OpenDocument(uri, DocumentType.MARKDOWN), a)
    }

    @Test fun unknownTypesAndFileUrisAreRejectedWithAReason() {
        val zip = IntentRouter.route(IntentRouter.ACTION_VIEW, uri, null, "application/octet-stream", "a.zip", null)
        assertTrue(zip is IncomingAction.Unsupported)
        val file = IntentRouter.route(IntentRouter.ACTION_VIEW, "file:///sdcard/a.md", null, null, "a.md", null)
        assertTrue(file is IncomingAction.Unsupported)
        val empty = IntentRouter.route(IntentRouter.ACTION_SEND, null, null, "text/plain", null, "  ")
        assertTrue(empty is IncomingAction.Unsupported)
    }

    @Test fun launcherIntentDoesNothing() {
        assertEquals(IncomingAction.None, IntentRouter.route("android.intent.action.MAIN", null, null, null, null, null))
        assertEquals(IncomingAction.None, IntentRouter.route(null, null, null, null, null, null))
    }
}
