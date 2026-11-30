package dev.markforge.core.data

import dev.markforge.core.data.repo.SafFileRepository
import dev.markforge.core.data.util.SafUris
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SafUrisTest {
    @Test fun documentIdUriGivesFileName() {
        assertEquals(
            "notes.md",
            SafUris.displayNameFallback("content://com.android.externalstorage.documents/document/primary%3ADownload%2Fnotes.md"),
        )
    }

    @Test fun plusAndUnicodeSurviveDecoding() {
        assertEquals("C++ notes.md", SafUris.displayNameFallback("content://x/y/C%2B%2B%20notes.md"))
        assertEquals("C+notes.md", SafUris.displayNameFallback("content://x/y/C+notes.md"))
        assertEquals("অধ্যায়.md", SafUris.displayNameFallback("file:///sdcard/%E0%A6%85%E0%A6%A7%E0%A7%8D%E0%A6%AF%E0%A6%BE%E0%A6%AF%E0%A6%BC.md"))
    }

    @Test fun opaqueIdsFallBackToSomething() {
        assertEquals("1234", SafUris.displayNameFallback("content://media/external/file/1234?x=1"))
        assertEquals("document", SafUris.displayNameFallback(""))
        assertTrue(SafUris.isContentUri("content://a/b"))
    }

    @Test fun utf8BomIsDropped() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "# Hi".toByteArray()
        assertEquals("# Hi", SafFileRepository.decodeUtf8(bytes))
        assertEquals("বাংলা", SafFileRepository.decodeUtf8("বাংলা".toByteArray()))
    }
}
