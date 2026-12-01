package dev.markforge.core.designsystem.component

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.markforge.core.model.PdfColorMatrices
import dev.markforge.core.model.PdfReadingConfig
import dev.markforge.core.model.PdfThemeMode

/** ColorFilter for a PDF reading config, or null for Original. */
fun pdfColorFilter(config: PdfReadingConfig): ColorFilter? =
    PdfColorMatrices.forConfig(config)?.let { ColorFilter.colorMatrix(ColorMatrix(it)) }

fun pdfThemeLabel(mode: PdfThemeMode): String = when (mode) {
    PdfThemeMode.ORIGINAL -> "Original"
    PdfThemeMode.SEPIA -> "Warm paper"
    PdfThemeMode.DARK -> "Dark"
    PdfThemeMode.NIGHT -> "Night"
    PdfThemeMode.CUSTOM -> "Custom"
}

/** A tiny printed page (heading, text, red figure, blue link) for previewing PDF themes. */
@Composable
fun rememberSamplePage(): ImageBitmap = remember {
    val w = 120
    val h = 160
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(android.graphics.Color.WHITE)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.color = android.graphics.Color.BLACK
    c.drawRect(12f, 14f, 82f, 24f, p)
    p.color = android.graphics.Color.rgb(60, 60, 60)
    var y = 34f
    repeat(5) {
        c.drawRect(12f, y, if (it == 4) 70f else 108f, y + 4f, p)
        y += 9f
    }
    p.color = android.graphics.Color.rgb(214, 48, 49)
    c.drawCircle(40f, 106f, 18f, p)
    p.color = android.graphics.Color.rgb(9, 105, 218)
    c.drawRect(66f, 92f, 108f, 120f, p)
    p.color = android.graphics.Color.rgb(60, 60, 60)
    y = 134f
    repeat(2) {
        c.drawRect(12f, y, 108f, y + 4f, p)
        y += 9f
    }
    bmp.asImageBitmap()
}

@Composable
fun PdfThemeTile(
    config: PdfReadingConfig,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = pdfThemeLabel(config.mode),
) {
    val page = rememberSamplePage()
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier.clickable(role = Role.RadioButton, onClickLabel = "Use $label") { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            page,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            colorFilter = pdfColorFilter(config),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.75f)
                .clip(shape)
                .border(
                    if (selected) 2.5.dp else 1.dp,
                    if (selected) MaterialTheme.colorScheme.primary else Color(0x33808080),
                    shape,
                ),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}
