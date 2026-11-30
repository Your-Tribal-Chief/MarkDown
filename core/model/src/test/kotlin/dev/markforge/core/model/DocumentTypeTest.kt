package dev.markforge.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class DocumentTypeTest {
    @Test fun extensionsMapCaseInsensitively() {
        assertEquals(DocumentType.MARKDOWN, DocumentType.fromFileName("Notes.MD"))
        assertEquals(DocumentType.MARKDOWN, DocumentType.fromFileName("a.markdown"))
        assertEquals(DocumentType.LATEX, DocumentType.fromFileName("paper.tex"))
        assertEquals(DocumentType.PDF, DocumentType.fromFileName("x.y.PDF"))
        assertEquals(DocumentType.TEXT, DocumentType.fromFileName("readme.txt"))
    }

    @Test fun missingOrTrailingDotIsUnknown() {
        assertEquals(DocumentType.UNKNOWN, DocumentType.fromFileName("Makefile"))
        assertEquals(DocumentType.UNKNOWN, DocumentType.fromFileName("weird."))
        assertEquals(DocumentType.UNKNOWN, DocumentType.fromFileName(null))
    }

    @Test fun mimeIgnoresParameters() {
        assertEquals(DocumentType.MARKDOWN, DocumentType.fromMime("text/markdown; charset=utf-8"))
        assertEquals(DocumentType.PDF, DocumentType.fromMime("APPLICATION/PDF"))
        assertEquals(DocumentType.UNKNOWN, DocumentType.fromMime("application/octet-stream"))
    }

    @Test fun fileNameBeatsGenericMimeFromMessagingApps() {
        // WhatsApp/Telegram often send .md files as text/plain or octet-stream.
        assertEquals(DocumentType.MARKDOWN, DocumentType.resolve("chat.md", "text/plain"))
        assertEquals(DocumentType.LATEX, DocumentType.resolve("hw.tex", "application/octet-stream"))
        assertEquals(DocumentType.PDF, DocumentType.resolve(null, "application/pdf"))
    }
}
