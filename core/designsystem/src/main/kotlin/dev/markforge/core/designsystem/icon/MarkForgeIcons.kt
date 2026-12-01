package dev.markforge.core.designsystem.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Line icons drawn for MarkForge (tinted by Icon(), so the stroke color here is irrelevant). */
object MarkForgeIcons {
    private fun line(name: String, block: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block,
        ).build()

    private fun PathBuilder.rect(l: Float, t: Float, r: Float, b: Float) {
        moveTo(l, t); lineTo(r, t); lineTo(r, b); lineTo(l, b); close()
    }

    private fun PathBuilder.circle(cx: Float, cy: Float, radius: Float) {
        moveTo(cx + radius, cy)
        arcTo(radius, radius, 0f, true, true, cx - radius, cy)
        arcTo(radius, radius, 0f, true, true, cx + radius, cy)
        close()
    }

    val Library: ImageVector by lazy {
        line("Library") {
            rect(4f, 4f, 8f, 20f)
            rect(9.5f, 6f, 13.5f, 20f)
            moveTo(15.2f, 6.6f); lineTo(19f, 5.6f); lineTo(21.2f, 19.2f); lineTo(17.4f, 20.2f); close()
        }
    }

    val Paste: ImageVector by lazy {
        line("Paste") {
            moveTo(9f, 4.5f); lineTo(6f, 4.5f); lineTo(6f, 21f); lineTo(18f, 21f); lineTo(18f, 4.5f); lineTo(15f, 4.5f)
            rect(9f, 3f, 15f, 6.5f)
            moveTo(9f, 11f); lineTo(15f, 11f)
            moveTo(9f, 15f); lineTo(13f, 15f)
        }
    }

    val Sigma: ImageVector by lazy {
        line("Sigma") {
            moveTo(17.5f, 6.5f); lineTo(17.5f, 4.5f); lineTo(6.5f, 4.5f); lineTo(12.5f, 12f)
            lineTo(6.5f, 19.5f); lineTo(17.5f, 19.5f); lineTo(17.5f, 17.5f)
        }
    }

    val Document: ImageVector by lazy {
        line("Document") {
            moveTo(6f, 3f); lineTo(14f, 3f); lineTo(19f, 8f); lineTo(19f, 21f); lineTo(6f, 21f); close()
            moveTo(14f, 3f); lineTo(14f, 8f); lineTo(19f, 8f)
        }
    }

    val Tune: ImageVector by lazy {
        line("Tune") {
            moveTo(4f, 7f); lineTo(7f, 7f); moveTo(11f, 7f); lineTo(20f, 7f)
            circle(9f, 7f, 2f)
            moveTo(4f, 12f); lineTo(13f, 12f); moveTo(17f, 12f); lineTo(20f, 12f)
            circle(15f, 12f, 2f)
            moveTo(4f, 17f); lineTo(5f, 17f); moveTo(9f, 17f); lineTo(20f, 17f)
            circle(7f, 17f, 2f)
        }
    }

    val FolderOpen: ImageVector by lazy {
        line("FolderOpen") {
            moveTo(3f, 18.5f); lineTo(3f, 5.5f); lineTo(9f, 5.5f); lineTo(11f, 7.5f); lineTo(19f, 7.5f); lineTo(19f, 10f)
            moveTo(3f, 18.5f); lineTo(6f, 10f); lineTo(21.5f, 10f); lineTo(18.5f, 18.5f); close()
        }
    }

    val Add: ImageVector by lazy {
        line("Add") { moveTo(12f, 5f); lineTo(12f, 19f); moveTo(5f, 12f); lineTo(19f, 12f) }
    }

    val Back: ImageVector by lazy {
        line("Back") { moveTo(15f, 5f); lineTo(8f, 12f); lineTo(15f, 19f) }
    }

    val Close: ImageVector by lazy {
        line("Close") { moveTo(6f, 6f); lineTo(18f, 18f); moveTo(18f, 6f); lineTo(6f, 18f) }
    }

    val Search: ImageVector by lazy {
        line("Search") {
            circle(10.5f, 10.5f, 6f)
            moveTo(15f, 15f); lineTo(20f, 20f)
        }
    }

    val Contents: ImageVector by lazy {
        line("Contents") {
            moveTo(4f, 6f); lineTo(20f, 6f)
            moveTo(8f, 10f); lineTo(20f, 10f)
            moveTo(8f, 14f); lineTo(20f, 14f)
            moveTo(4f, 18f); lineTo(20f, 18f)
        }
    }

    val More: ImageVector by lazy {
        line("More") {
            circle(12f, 5.5f, 0.9f)
            circle(12f, 12f, 0.9f)
            circle(12f, 18.5f, 0.9f)
        }
    }

    val ChevronUp: ImageVector by lazy {
        line("ChevronUp") { moveTo(6f, 15f); lineTo(12f, 9f); lineTo(18f, 15f) }
    }

    val ChevronDown: ImageVector by lazy {
        line("ChevronDown") { moveTo(6f, 9f); lineTo(12f, 15f); lineTo(18f, 9f) }
    }

    val Palette: ImageVector by lazy {
        line("Palette") {
            moveTo(12f, 3.5f)
            arcTo(8.5f, 8.5f, 0f, true, false, 12f, 20.5f)
            lineTo(13.2f, 20.5f)
            arcTo(1.6f, 1.6f, 0f, false, false, 14.1f, 17.6f)
            arcTo(1.6f, 1.6f, 0f, false, true, 15.3f, 15f)
            lineTo(17f, 15f)
            arcTo(3.5f, 3.5f, 0f, false, false, 20.5f, 11.5f)
            arcTo(8.5f, 8.2f, 0f, false, false, 12f, 3.5f)
            close()
            circle(8f, 11f, 1f)
            circle(11f, 7.5f, 1f)
            circle(15.5f, 8.5f, 1f)
        }
    }

    val Grid: ImageVector by lazy {
        line("Grid") {
            rect(4f, 4f, 10.5f, 10.5f)
            rect(13.5f, 4f, 20f, 10.5f)
            rect(4f, 13.5f, 10.5f, 20f)
            rect(13.5f, 13.5f, 20f, 20f)
        }
    }

    val Share: ImageVector by lazy {
        line("Share") {
            moveTo(12f, 15f); lineTo(12f, 3.5f)
            moveTo(7.5f, 8f); lineTo(12f, 3.5f); lineTo(16.5f, 8f)
            moveTo(5f, 12f); lineTo(5f, 20f); lineTo(19f, 20f); lineTo(19f, 12f)
        }
    }

    val Pages: ImageVector by lazy {
        line("Pages") {
            rect(7f, 3f, 17f, 10f)
            rect(7f, 14f, 17f, 21f)
        }
    }

    val Swipe: ImageVector by lazy {
        line("Swipe") {
            rect(8f, 5f, 16f, 19f)
            moveTo(4.5f, 9f); lineTo(2.5f, 12f); lineTo(4.5f, 15f)
            moveTo(19.5f, 9f); lineTo(21.5f, 12f); lineTo(19.5f, 15f)
        }
    }
}
