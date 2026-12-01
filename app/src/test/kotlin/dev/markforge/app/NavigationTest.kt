package dev.markforge.app

import dev.markforge.app.navigation.Routes
import dev.markforge.app.navigation.TopLevelDestination
import dev.markforge.core.model.DocumentType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLDecoder

class NavigationTest {
    @Test fun fiveTabsInSpecOrder() {
        assertEquals(listOf("Library", "Paste", "LaTeX", "PDF", "Settings"), TopLevelDestination.entries.map { it.label })
    }

    @Test fun routeLookup() {
        assertEquals(TopLevelDestination.PDF, TopLevelDestination.fromRoute("pdf"))
        assertNull(TopLevelDestination.fromRoute(Routes.PREVIEW_PATTERN))
        assertNull(TopLevelDestination.fromRoute("pdfx"))
    }

    @Test fun previewRouteEncodesUriSafely() {
        val uri = "content://a/document/primary%3ADownload%2Fx y+z.md?q=1&w=2"
        val route = Routes.preview(uri, DocumentType.MARKDOWN)
        val encoded = route.substringAfter("uri=")
        assertTrue(route.startsWith("preview/MARKDOWN?uri="))
        assertFalse(encoded.contains("&") || encoded.contains("+") || encoded.contains(" "))
        assertEquals(uri, URLDecoder.decode(encoded, "UTF-8"))
    }

    @Test fun tabBarHiddenOnReaders() {
        assertTrue(Routes.showsTabBar("library"))
        assertTrue(Routes.showsTabBar(null))
        assertFalse(Routes.showsTabBar(Routes.PREVIEW_PATTERN))
    }

    @Test fun markdownAndTextOpenInReaderOthersInViewer() {
        assertTrue(Routes.forDocument("content://a/1", DocumentType.MARKDOWN).startsWith("reader?uri="))
        assertTrue(Routes.forDocument("content://a/2", DocumentType.TEXT).startsWith("reader?uri="))
        assertTrue(Routes.forDocument("content://a/3", DocumentType.PDF).startsWith("pdfview?uri="))
        assertTrue(Routes.forDocument("content://a/4", DocumentType.TEX).startsWith("preview/TEX?uri="))
    }

    @Test fun readersHideTheTabBar() {
        assertFalse(Routes.showsTabBar(Routes.READER_PATTERN))
        assertFalse(Routes.showsTabBar(Routes.PASTE_PREVIEW))
        assertTrue(Routes.showsTabBar("paste"))
    }

    @Test fun fullScreenRoutesNeverMatchATab() {
        listOf(Routes.PDF_READER_PATTERN, Routes.pdf("content://x/1"), Routes.THEME_STUDIO, Routes.LATEX_PROJECT_PATTERN, Routes.latexProject("My Thesis")).forEach {
            assertNull(it, TopLevelDestination.fromRoute(it))
            assertFalse(Routes.showsTabBar(it))
        }
    }
}
