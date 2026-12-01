package dev.markforge.app.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import dev.markforge.core.designsystem.icon.MarkForgeIcons
import dev.markforge.core.model.DocumentType
import java.net.URLEncoder

enum class TopLevelDestination(val route: String, val label: String) {
    LIBRARY("library", "Library"),
    PASTE("paste", "Paste"),
    LATEX("latex", "LaTeX"),
    PDF("pdf", "PDF"),
    SETTINGS("settings", "Settings");

    val icon: ImageVector
        get() = when (this) {
            LIBRARY -> MarkForgeIcons.Library
            PASTE -> MarkForgeIcons.Paste
            LATEX -> MarkForgeIcons.Sigma
            PDF -> MarkForgeIcons.Document
            SETTINGS -> Icons.Outlined.Settings
        }

    companion object {
        fun fromRoute(route: String?): TopLevelDestination? =
            entries.firstOrNull { route == it.route || route?.startsWith(it.route + "?") == true }
    }
}

object Routes {
    const val PREVIEW_PATTERN = "preview/{type}?uri={uri}"
    const val READER_PATTERN = "reader?uri={uri}"
    const val PASTE_PREVIEW = "paste/read"
    const val PDF_READER_PATTERN = "pdfview?uri={uri}"
    const val THEME_STUDIO = "settings/themes"
    const val LATEX_PROJECT_PATTERN = "latexproject?name={name}"
    const val ARG_NAME = "name"
    const val ARG_TYPE = "type"
    const val ARG_URI = "uri"

    private fun enc(uri: String) = URLEncoder.encode(uri, "UTF-8").replace("+", "%20")

    fun preview(uri: String, type: DocumentType): String = "preview/${type.name}?uri=" + enc(uri)

    fun reader(uri: String): String = "reader?uri=" + enc(uri)

    fun pdf(uri: String): String = "pdfview?uri=" + enc(uri)

    fun latexProject(name: String): String = "latexproject?name=" + enc(name)

    /** Markdown and text open in the reader, PDFs in the PDF reader, LaTeX/BibTeX source in the source viewer. */
    fun forDocument(uri: String, type: DocumentType): String = when (type) {
        DocumentType.MARKDOWN, DocumentType.TEXT -> reader(uri)
        DocumentType.PDF -> pdf(uri)
        else -> preview(uri, type)
    }

    /** The tab bar is hidden on full-screen readers. */
    fun showsTabBar(route: String?): Boolean = route == null || TopLevelDestination.fromRoute(route) != null
}
