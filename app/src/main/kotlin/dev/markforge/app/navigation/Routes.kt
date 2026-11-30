package dev.markforge.app.navigation

import java.net.URLDecoder
import java.net.URLEncoder

enum class Tab(val route: String, val label: String) {
    LIBRARY("library", "Library"),
    PASTE("paste", "Paste"),
    LATEX("latex", "LaTeX"),
    PDF("pdf", "PDF"),
    SETTINGS("settings", "Settings");

    companion object {
        fun fromRoute(route: String?): Tab? = entries.firstOrNull { route?.startsWith(it.route) == true }
    }
}

object Routes {
    const val DOCUMENT = "document?uri={uri}"
    const val ARG_URI = "uri"

    /** Percent-encodes with %20 for spaces, which Navigation's decoder understands. */
    fun document(uri: String): String =
        "document?uri=" + URLEncoder.encode(uri, "UTF-8").replace("+", "%20")

    fun decode(arg: String): String = URLDecoder.decode(arg.replace("+", "%2B"), "UTF-8")

    fun isDocument(route: String?): Boolean = route?.startsWith("document") == true
}
