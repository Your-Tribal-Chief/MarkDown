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
}
