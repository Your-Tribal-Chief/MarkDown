package dev.markforge.core.data

import dev.markforge.core.data.files.SafNames
import dev.markforge.core.data.files.TextDecoding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FileHelpersTest {
    @Test fun namesFromDocumentProviderUris() {
        assertEquals("notes.md", SafNames.fromUriString("content://com.android.externalstorage.documents/document/primary%3ADownload%2Fnotes.md"))
        assertEquals("রিপোর্ট.md", SafNames.fromUriString("content://x/document/primary%3A%E0%A6%B0%E0%A6%BF%E0%A6%AA%E0%A7%8B%E0%A6%B0%E0%A7%8D%E0%A6%9F.md"))
        assertEquals("a+b.tex", SafNames.fromUriString("file:///sdcard/a+b.tex?x=1"))
        assertNull(SafNames.fromUriString(""))
    }

    @Test fun decodesBomsAndBangla() {
        val bangla = "বাংলা ✓"
        assertEquals(bangla, TextDecoding.decode(bangla.toByteArray(Charsets.UTF_8)))
        assertEquals(bangla, TextDecoding.decode(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + bangla.toByteArray()))
        assertEquals(bangla, TextDecoding.decode(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + bangla.toByteArray(Charsets.UTF_16LE)))
        assertEquals(bangla, TextDecoding.decode(byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + bangla.toByteArray(Charsets.UTF_16BE)))
    }
}
