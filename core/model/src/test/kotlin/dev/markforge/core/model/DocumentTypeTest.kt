package dev.markforge.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DocumentTypeTest {
    @Test fun extensionWinsOverGenericMime() {
        assertEquals(DocumentType.MARKDOWN, DocumentType.resolve("text/plain", "notes.md"))
        assertEquals(DocumentType.MARKDOWN, DocumentType.resolve("application/octet-stream", "Chat Export.MARKDOWN"))
        assertEquals(DocumentType.TEX, DocumentType.resolve("application/octet-stream", "thesis.tex"))
        assertEquals(DocumentType.PDF, DocumentType.resolve(null, "/storage/emulated/0/Download/paper.PDF"))
    }

    @Test fun mimeUsedWhenNameHasNoExtension() {
        assertEquals(DocumentType.MARKDOWN, DocumentType.resolve("text/markdown; charset=utf-8", "msg_123"))
        assertEquals(DocumentType.PDF, DocumentType.resolve("application/pdf", null))
        assertEquals(DocumentType.TEX, DocumentType.resolve("text/x-tex", ""))
        assertEquals(DocumentType.TEXT, DocumentType.resolve("text/plain", "README"))
    }

    @Test fun unknownStaysUnknown() {
        assertEquals(DocumentType.UNKNOWN, DocumentType.resolve("image/png", "cat.png"))
        assertEquals(DocumentType.UNKNOWN, DocumentType.resolve(null, null))
    }

    @Test fun extensionEdgeCases() {
        assertNull(DocumentType.extensionOf(".bashrc"))
        assertNull(DocumentType.extensionOf("trailingdot."))
        assertEquals("gz", DocumentType.extensionOf("archive.tar.gz"))
        assertEquals("md", DocumentType.extensionOf("folder.v2/readme.md"))
    }
}
