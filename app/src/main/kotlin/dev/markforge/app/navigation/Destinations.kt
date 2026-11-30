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
    const val ARG_TYPE = "type"
    const val ARG_URI = "uri"

    fun preview(uri: String, type: DocumentType): String =
        "preview/${type.name}?uri=" + URLEncoder.encode(uri, "UTF-8").replace("+", "%20")

    /** The tab bar is hidden on full-screen readers. */
    fun showsTabBar(route: String?): Boolean = route == null || TopLevelDestination.fromRoute(route) != null
}
