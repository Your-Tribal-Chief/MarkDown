package dev.markforge.feature.pdf.reader

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.markforge.core.data.repo.SafFileRepository
import dev.markforge.core.data.repo.SettingsRepository
import dev.markforge.core.model.PdfPagingMode
import dev.markforge.core.model.PdfReadingConfig
import dev.markforge.core.model.PdfThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PdfUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val title: String = "",
    val session: PdfDocumentSession? = null,
    val config: PdfReadingConfig = PdfReadingConfig(),
)

private data class Doc(val loading: Boolean = true, val error: String? = null, val title: String = "", val session: PdfDocumentSession? = null)

class PdfReaderViewModel(
    val uri: String,
    private val appContext: Context,
    private val files: SafFileRepository,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val doc = MutableStateFlow(Doc())

    val state: StateFlow<PdfUiState> = combine(doc, settings.pdfReading) { d, cfg ->
        PdfUiState(d.loading, d.error, d.title, d.session, cfg)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PdfUiState())

    /** Survives configuration changes so rotation keeps your place. */
    var currentPage: Int = 0

    init {
        viewModelScope.launch {
            val parsed = Uri.parse(uri)
            val title = runCatching { files.describe(parsed).displayName }.getOrDefault("PDF")
            runCatching { PdfDocumentSession.open(appContext, parsed) }
                .onSuccess { s -> doc.update { it.copy(loading = false, title = title, session = s) } }
                .onFailure { e -> doc.update { it.copy(loading = false, title = title, error = e.message ?: "Couldn't open this PDF.") } }
        }
    }

    fun setMode(mode: PdfThemeMode) {
        viewModelScope.launch { settings.updatePdfReading { it.copy(mode = mode) } }
    }

    fun setCustomColors(background: Long, text: Long) {
        viewModelScope.launch {
            settings.updatePdfReading { it.copy(mode = PdfThemeMode.CUSTOM, customBackground = background, customText = text) }
        }
    }

    fun setPaging(paging: PdfPagingMode) {
        viewModelScope.launch { settings.updatePdfReading { it.copy(paging = paging) } }
    }

    override fun onCleared() {
        doc.value.session?.close()
    }
}
