package dev.markforge.app

import dev.markforge.app.navigation.IncomingRoute
import dev.markforge.app.navigation.IntentRouter
import dev.markforge.app.navigation.IntentRouter.ACTION_SEND
import dev.markforge.app.navigation.IntentRouter.ACTION_VIEW
import dev.markforge.core.model.DocumentType
import org.junit.Assert.assertEquals
import org.junit.Test

class IntentRouterTest {
    @Test fun whatsappMarkdownSentAsOctetStreamOpensAsMarkdown() {
        val r = IntentRouter.route(ACTION_VIEW, "content://wa/doc/1", null, "application/octet-stream", "notes.md", null)
        assertEquals(IncomingRoute.OpenDocument("content://wa/doc/1", DocumentType.MARKDOWN), r)
    }

    @Test fun viewPdfAndTex() {
        assertEquals(
            IncomingRoute.OpenDocument("content://x/1", DocumentType.PDF),
            IntentRouter.route(ACTION_VIEW, "content://x/1", null, "application/pdf", null, null),
        )
        assertEquals(
            IncomingRoute.OpenDocument("content://x/2", DocumentType.TEX),
            IntentRouter.route(ACTION_VIEW, "content://x/2", null, "text/plain", "paper.tex", null),
        )
    }

    @Test fun sendStreamBehavesLikeView() {
        val r = IntentRouter.route(ACTION_SEND, null, "content://tg/9", "text/markdown", "answer", null)
        assertEquals(IncomingRoute.OpenDocument("content://tg/9", DocumentType.MARKDOWN), r)
    }

    @Test fun sharedTextGoesToPaste() {
        val text = "Here is the proof: \\[ e^{i\\pi} + 1 = 0 \\]"
        assertEquals(IncomingRoute.PasteText(text), IntentRouter.route(ACTION_SEND, null, null, "text/plain", null, text))
    }

    @Test fun unknownTextExtensionStillReadable() {
        val r = IntentRouter.route(ACTION_VIEW, "content://x/log", null, "text/x-log", "build.log", null)
        assertEquals(IncomingRoute.OpenDocument("content://x/log", DocumentType.TEXT), r)
    }

    @Test fun binaryWeCantReadIsReported() {
        val r = IntentRouter.route(ACTION_VIEW, "content://x/zip", null, "application/octet-stream", "a.zip", null)
        assertEquals(IncomingRoute.Unsupported("a.zip"), r)
    }

    @Test fun emptyOrForeignIntentsAreIgnored() {
        assertEquals(IncomingRoute.Ignore, IntentRouter.route(ACTION_SEND, null, null, "text/plain", null, "   "))
        assertEquals(IncomingRoute.Ignore, IntentRouter.route(ACTION_VIEW, null, null, null, null, null))
        assertEquals(IncomingRoute.Ignore, IntentRouter.route("android.intent.action.MAIN", null, null, null, null, null))
    }
}
