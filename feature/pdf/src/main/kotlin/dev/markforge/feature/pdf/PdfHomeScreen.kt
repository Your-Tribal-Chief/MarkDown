package dev.markforge.feature.pdf

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.markforge.core.data.repo.RecentFilesRepository
import dev.markforge.core.designsystem.component.GlassPillButton
import dev.markforge.core.designsystem.component.LargeTitle
import dev.markforge.core.designsystem.component.LiquidGlassCard
import dev.markforge.core.designsystem.icon.MarkForgeIcons
import dev.markforge.core.model.DocumentRef
import dev.markforge.core.model.DocumentType
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.koin.androidx.compose.koinViewModel

class PdfHomeViewModel(recents: RecentFilesRepository) : ViewModel() {
    val pdfs: StateFlow<List<DocumentRef>> = recents.observeRecent(50)
        .map { list -> list.filter { it.type == DocumentType.PDF } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

@Composable
fun PdfHomeScreen(
    contentPadding: PaddingValues,
    onOpenPdf: () -> Unit,
    onOpenRecent: (DocumentRef) -> Unit,
    viewModel: PdfHomeViewModel = koinViewModel(),
) {
    val pdfs by viewModel.pdfs.collectAsStateWithLifecycle()
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(top = 12.dp, bottom = contentPadding.calculateBottomPadding()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            LargeTitle("PDF", subtitle = "Read papers and compiled LaTeX with zoom, thumbnails and night themes.")
            Spacer(Modifier.height(16.dp))
            GlassPillButton("Open PDF", onOpenPdf, icon = MarkForgeIcons.FolderOpen, prominent = true, modifier = Modifier.padding(horizontal = 16.dp))
            Spacer(Modifier.height(4.dp))
        }
        if (pdfs.isEmpty()) {
            item {
                LiquidGlassCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                    Text("No PDFs yet", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "PDFs you open here or with \u201cOpen with MarkForge\u201d show up in this list.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        items(pdfs, key = { it.uri }) { ref ->
            LiquidGlassCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), onClick = { onOpenRecent(ref) }) {
                Text(ref.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
