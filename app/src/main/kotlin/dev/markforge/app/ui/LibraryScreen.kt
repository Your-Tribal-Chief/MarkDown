package dev.markforge.app.ui

import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.markforge.core.data.repo.LibraryRepository
import dev.markforge.core.data.repo.RecentFilesRepository
import dev.markforge.core.designsystem.component.GlassPillButton
import dev.markforge.core.designsystem.component.LargeTitle
import dev.markforge.core.designsystem.component.LiquidGlassCard
import dev.markforge.core.designsystem.icon.MarkForgeIcons
import dev.markforge.core.designsystem.theme.LocalGlassConfig
import dev.markforge.core.designsystem.theme.MarkForgeFonts
import dev.markforge.core.model.DocumentRef
import dev.markforge.core.model.DocumentType
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import java.io.File

class LibraryViewModel(
    private val recents: RecentFilesRepository,
    private val library: LibraryRepository,
) : ViewModel() {
    val items: StateFlow<List<DocumentRef>?> =
        recents.observeRecent().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val saved: StateFlow<List<DocumentRef>> = library.observeFiles()
        .map { files -> files.map { DocumentRef(Uri.fromFile(it).toString(), it.name, DocumentType.MARKDOWN, it.length(), it.lastModified()) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun remove(uri: String) {
        viewModelScope.launch { recents.remove(uri) }
    }

    /** Deletes a note saved from Quick Paste (and its recents entry). */
    fun deleteSaved(ref: DocumentRef) {
        viewModelScope.launch {
            Uri.parse(ref.uri).path?.let { library.delete(File(it)) }
            recents.remove(ref.uri)
        }
    }
}

@Composable
fun LibraryScreen(
    contentPadding: PaddingValues,
    onOpenFile: () -> Unit,
    onOpenPaste: () -> Unit,
    onOpenRecent: (DocumentRef) -> Unit,
    viewModel: LibraryViewModel = koinViewModel(),
) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(top = 12.dp, bottom = contentPadding.calculateBottomPadding()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            LargeTitle("Library", subtitle = "Markdown, LaTeX and PDF files you've opened.")
            Spacer(Modifier.height(16.dp))
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassPillButton("Open file", onOpenFile, icon = MarkForgeIcons.FolderOpen, prominent = true)
                GlassPillButton("Quick Paste", onOpenPaste, icon = MarkForgeIcons.Paste)
            }
            Spacer(Modifier.height(8.dp))
        }
        val list = items
        if (list != null && list.isEmpty()) {
            item {
                LiquidGlassCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                    Text("No files yet", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Open a .md, .tex or .pdf file, or choose \u201cOpen with MarkForge\u201d from WhatsApp, Telegram or Files.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (!list.isNullOrEmpty()) {
            item { SectionLabel("Recent") }
        }
        items(list.orEmpty(), key = { "r:" + it.uri }) { ref ->
            RecentRow(ref, onOpen = { onOpenRecent(ref) }, onRemove = { viewModel.remove(ref.uri) }, removeLabel = "Remove ${ref.displayName} from recents")
        }
        if (saved.isNotEmpty()) {
            item { SectionLabel("Saved in MarkForge") }
        }
        items(saved, key = { "s:" + it.uri }) { ref ->
            RecentRow(ref, onOpen = { onOpenRecent(ref) }, onRemove = { viewModel.deleteSaved(ref) }, removeLabel = "Delete ${ref.displayName}")
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 22.dp, top = 8.dp),
    )
}

@Composable
private fun RecentRow(ref: DocumentRef, onOpen: () -> Unit, onRemove: () -> Unit, removeLabel: String) {
    LiquidGlassCard(
        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
        onClick = onOpen,
        contentPadding = PaddingValues(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TypeBadge(ref.type)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(ref.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    DateUtils.getRelativeTimeSpanString(ref.lastOpenedEpochMs).toString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onRemove) {
                Icon(MarkForgeIcons.Close, contentDescription = removeLabel, Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun TypeBadge(type: DocumentType) {
    val label = when (type) {
        DocumentType.MARKDOWN -> "MD"
        DocumentType.TEX -> "TEX"
        DocumentType.BIB -> "BIB"
        DocumentType.PDF -> "PDF"
        DocumentType.TEXT, DocumentType.UNKNOWN -> "TXT"
    }
    val tint = Color(LocalGlassConfig.current.tintArgb)
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.22f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall.copy(fontFamily = MarkForgeFonts.Mono))
    }
}
