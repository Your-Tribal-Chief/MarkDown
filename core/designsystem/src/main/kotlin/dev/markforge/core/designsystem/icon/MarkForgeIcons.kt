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
}
