package dev.markforge.app

import dev.markforge.app.navigation.Routes
import dev.markforge.app.navigation.Tab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutesTest {
    @Test fun documentRouteRoundTripsAwkwardUris() {
        val uris = listOf(
            "content://com.android.externalstorage.documents/document/primary%3ADownload%2Fmy notes.md",
            "content://x/a+b&c=d?e#f",
            "content://x/বাংলা.md",
        )
        uris.forEach { u ->
            val route = Routes.document(u)
            assertFalse(route.contains(' '))
            assertFalse(route.substringAfter("uri=").contains('&'))
            assertEquals(u, Routes.decode(route.substringAfter("uri=")))
        }
    }

    @Test fun tabsResolveFromRoutes() {
        assertEquals(Tab.LATEX, Tab.fromRoute("latex"))
        assertNull(Tab.fromRoute("document?uri=x"))
        assertNull(Tab.fromRoute(null))
        assertTrue(Routes.isDocument("document?uri={uri}"))
        assertEquals(5, Tab.entries.map { it.route }.toSet().size)
    }
}
