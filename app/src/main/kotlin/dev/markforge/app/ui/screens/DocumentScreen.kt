package dev.markforge.app.ui.screens

import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.markforge.app.ui.ScreenChrome
import dev.markforge.core.data.RecentFilesRepository
import dev.markforge.core.data.files.FileRepository
import dev.markforge.core.designsystem.glass.LiquidGlassCard
import dev.markforge.core.model.DocumentType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

sealed interface DocumentUiState {
    data object Loading : DocumentUiState
    data class Text(val name: String, val type: DocumentType, val body: String) : DocumentUiState
    data class Pdf(val name: String) : DocumentUiState
    data class Error(val message: String) : DocumentUiState
}

class DocumentViewModel(
    private val uri: String,
    private val files: FileRepository,
    private val recents: RecentFilesRepository,
) : ViewModel() {
    private val _state = MutableStateFlow<DocumentUiState>(DocumentUiState.Loading)
    val state: StateFlow<DocumentUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            _state.value = runCatching {
                val parsed = Uri.parse(uri)
                val doc = files.describe(parsed)
                recents.record(doc)
                when (doc.type) {
                    DocumentType.PDF -> DocumentUiState.Pdf(doc.displayName)
                    else -> DocumentUiState.Text(doc.displayName, doc.type, files.readText(parsed))
                }
            }.getOrElse { DocumentUiState.Error(it.message ?: "Can't open this file.") }
        }
    }
}

/**
 * Phase 1 viewer: shows the file's source so "Open with" works end to end.
 * The rendered Markdown reader replaces this in Phase 2, the PDF reader in Phase 3.
 */
@Composable
fun DocumentScreen(uri: String) {
    val vm: DocumentViewModel = koinViewModel(key = uri) { parametersOf(uri) }
    val state by vm.state.collectAsStateWithLifecycle()
    val title = when (val s = state) {
        is DocumentUiState.Text -> s.name
        is DocumentUiState.Pdf -> s.name
        else -> "Document"
    }
    ScreenChrome(title = title, subtitle = (state as? DocumentUiState.Text)?.type?.badge(), showBack = true)

    when (val s = state) {
        DocumentUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is DocumentUiState.Error -> Column(Modifier.padding(ScreenPadding)) {
            ComingNextCard("Can't open this file", s.message)
        }
        is DocumentUiState.Pdf -> Column(Modifier.padding(ScreenPadding)) {
            ComingNextCard(
                "PDF saved to your library",
                "The built-in PDF reader with zoom, thumbnails, and reading themes arrives in Phase 3.",
            )
        }
        is DocumentUiState.Text -> Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(ScreenPadding),
        ) {
            if (s.type == DocumentType.MARKDOWN) {
                ComingNextCard(
                    "Showing the source",
                    "Rendered Markdown with math, code highlighting, and diagrams arrives in Phase 2.",
                )
            }
            LiquidGlassCard(Modifier.fillMaxWidth()) {
                SelectionContainer {
                    Text(
                        s.body,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    )
                }
            }
        }
    }
}
