package dev.markforge.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.markforge.app.ui.ScreenChrome
import dev.markforge.core.data.RecentFilesRepository
import dev.markforge.core.data.files.FileRepository
import dev.markforge.core.designsystem.glass.LiquidGlassCard
import dev.markforge.core.designsystem.glass.LiquidPillButton
import dev.markforge.core.model.Document
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import java.text.DateFormat
import java.util.Date

class LibraryViewModel(
    private val recents: RecentFilesRepository,
    private val files: FileRepository,
) : ViewModel() {
    val documents: StateFlow<List<Document>> =
        recents.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Records a picked file and returns the URI to open. */
    fun onPicked(uri: Uri): String {
        files.persistAccess(uri)
        val doc = files.describe(uri)
        viewModelScope.launch { recents.record(doc) }
        return doc.uri
    }

    fun remove(uri: String) = viewModelScope.launch { recents.remove(uri) }
}

val OpenableMimeTypes = arrayOf(
    "text/markdown", "text/x-markdown", "text/plain", "text/*",
    "application/x-tex", "application/x-latex", "application/pdf", "application/octet-stream",
)

@Composable
fun LibraryScreen(onOpen: (String) -> Unit, vm: LibraryViewModel = koinViewModel()) {
    val docs by vm.documents.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onOpen(vm.onPicked(uri))
    }
    ScreenChrome(title = "Library", subtitle = if (docs.isEmpty()) null else "${docs.size} recent")

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = ScreenPadding,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            LiquidPillButton(
                text = "Open a file",
                icon = Icons.Filled.Add,
                prominent = true,
                onClick = { picker.launch(OpenableMimeTypes) },
            )
        }
        if (docs.isEmpty()) {
            item {
                Spacer(Modifier.padding(top = 4.dp))
                LiquidGlassCard {
                    Text("No files yet", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "Open a Markdown, LaTeX, text, or PDF file, or choose MarkForge from " +
                            "\"Open with\" in Files, WhatsApp, or Telegram. Files you open show up here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        items(docs, key = { it.uri }) { doc ->
            DocumentRow(doc, onClick = { onOpen(doc.uri) }, onRemove = { vm.remove(doc.uri) })
        }
    }
}

@Composable
private fun DocumentRow(doc: Document, onClick: () -> Unit, onRemove: () -> Unit) {
    LiquidGlassCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(doc.type.badge(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    doc.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = listOf(
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(doc.lastOpenedAt)),
                    formatSize(doc.sizeBytes),
                ).filter { it.isNotBlank() }.joinToString("  ")
                Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Filled.Close, contentDescription = "Remove from recents", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
