package dev.markforge.app.ui

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.markforge.core.data.repo.SafFileRepository
import dev.markforge.core.data.util.SafUris
import dev.markforge.core.designsystem.component.GlassIconButton
import dev.markforge.core.designsystem.component.LiquidGlassCard
import dev.markforge.core.designsystem.component.LiquidGlassTopBar
import dev.markforge.core.designsystem.icon.MarkForgeIcons
import dev.markforge.core.designsystem.theme.MarkForgeFonts
import dev.markforge.core.model.DocumentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject

/**
 * Viewer for LaTeX/BibTeX source (plain text) and PDFs (rendered pages).
 * Markdown and text open in the formatted reader instead; the full PDF reader arrives in Phase 3.
 */
@Composable
fun DocumentPreviewScreen(uri: String, type: DocumentType, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        LiquidGlassTopBar(
            title = SafUris.displayNameFallback(uri),
            navigation = { GlassIconButton(MarkForgeIcons.Back, "Back", onBack) },
        )
        if (type == DocumentType.PDF) PdfPages(uri) else PlainText(uri, type)
    }
}

private sealed interface Loaded<out T> {
    data object Loading : Loaded<Nothing>
    data class Ready<T>(val value: T) : Loaded<T>
    data class Failed(val message: String) : Loaded<Nothing>
}

@Composable
private fun PlainText(uri: String, type: DocumentType, files: SafFileRepository = koinInject()) {
    var state by remember(uri) { mutableStateOf<Loaded<List<String>>>(Loaded.Loading) }
    LaunchedEffect(uri) {
        state = runCatching { files.readText(Uri.parse(uri)) }.fold(
            onSuccess = { text -> Loaded.Ready(text.lines().chunked(40).map { it.joinToString("\n") }) },
            onFailure = { Loaded.Failed(it.message ?: "Couldn't read the file.") },
        )
    }
    when (val s = state) {
        Loaded.Loading -> Centered { CircularProgressIndicator() }
        is Loaded.Failed -> ErrorCard(s.message)
        is Loaded.Ready -> {
            val font = if (type == DocumentType.TEX || type == DocumentType.BIB) MarkForgeFonts.Mono else MarkForgeFonts.Sans
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 48.dp),
            ) {
                items(s.value) { chunk ->
                    Text(
                        chunk,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = font),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
        }
    }
}

private class PdfDoc(val pfd: ParcelFileDescriptor, val renderer: PdfRenderer) {
    val lock = Mutex()
    val pageCount: Int = renderer.pageCount

    fun close() {
        runCatching { renderer.close() }
        runCatching { pfd.close() }
    }
}

@Composable
private fun PdfPages(uri: String) {
    val context = LocalContext.current
    var doc by remember(uri) { mutableStateOf<Loaded<PdfDoc>>(Loaded.Loading) }
    LaunchedEffect(uri) {
        doc = withContext(Dispatchers.IO) {
            runCatching {
                val pfd = context.contentResolver.openFileDescriptor(Uri.parse(uri), "r") ?: error("Couldn't open the PDF.")
                PdfDoc(pfd, PdfRenderer(pfd))
            }.fold({ Loaded.Ready(it) }, { Loaded.Failed(it.message ?: "Couldn't open the PDF.") })
        }
    }
    val ready = doc as? Loaded.Ready
    DisposableEffect(ready) { onDispose { ready?.value?.close() } }
    when (val d = doc) {
        Loaded.Loading -> Centered { CircularProgressIndicator() }
        is Loaded.Failed -> ErrorCard(d.message)
        is Loaded.Ready -> BoxWithConstraints(Modifier.fillMaxSize()) {
            val widthPx = with(LocalDensity.current) { (maxWidth - 24.dp).roundToPx() }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp, 8.dp, 12.dp, 48.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items((0 until d.value.pageCount).toList()) { index -> PdfPage(d.value, index, widthPx) }
            }
        }
    }
}

@Composable
private fun PdfPage(doc: PdfDoc, index: Int, widthPx: Int) {
    // PdfRenderer allows one open page at a time, so every page access goes through the lock.
    var bitmap by remember(doc, index, widthPx) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(doc, index, widthPx) {
        bitmap = withContext(Dispatchers.IO) {
            doc.lock.withLock {
                runCatching {
                    doc.renderer.openPage(index).use { page ->
                        val w = widthPx.coerceIn(1, 2400)
                        val h = (w * page.height.toFloat() / page.width).toInt().coerceAtLeast(1)
                        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                            it.eraseColor(android.graphics.Color.WHITE)
                            page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }
                }.getOrNull()
            }
        }
    }
    val ratio = bitmap?.let { it.width.toFloat() / it.height } ?: 0.707f
    Box(Modifier.fillMaxWidth().aspectRatio(ratio).clip(RoundedCornerShape(6.dp)).background(Color.White)) {
        bitmap?.let { Image(it.asImageBitmap(), contentDescription = "Page ${index + 1}", modifier = Modifier.fillMaxSize()) }
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun ErrorCard(message: String) {
    LiquidGlassCard(Modifier.padding(16.dp).fillMaxWidth().navigationBarsPadding()) {
        Text("Can't open this file", style = MaterialTheme.typography.titleMedium)
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
