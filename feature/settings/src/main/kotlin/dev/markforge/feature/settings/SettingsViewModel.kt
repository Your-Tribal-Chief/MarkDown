package dev.markforge.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.markforge.core.data.repo.CustomThemeRepository
import dev.markforge.core.data.repo.LibraryRepository
import dev.markforge.core.data.repo.SettingsRepository
import dev.markforge.core.data.util.StorageStats
import dev.markforge.core.model.GlassStyleConfig
import dev.markforge.core.model.PdfReadingConfig
import dev.markforge.core.model.PdfThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class StorageInfo(val notes: Int, val notesBytes: Long, val cacheBytes: Long, val latexProjects: Int = 0, val latexBytes: Long = 0)

/**
 * Slider drags update [config] instantly (live preview); the value is written to DataStore
 * after the finger settles, so dragging doesn't hammer the disk.
 */
@OptIn(FlowPreview::class)
class SettingsViewModel(
    private val repo: SettingsRepository,
    private val themes: CustomThemeRepository,
    private val library: LibraryRepository,
    private val cacheDir: File,
    private val latexRoot: File,
) : ViewModel() {
    private val draft = MutableStateFlow<GlassStyleConfig?>(null)

    val config: StateFlow<GlassStyleConfig> = combine(repo.glassConfig, draft) { stored, d -> d ?: stored }
        .stateIn(viewModelScope, SharingStarted.Eagerly, GlassStyleConfig())

    val pdf: StateFlow<PdfReadingConfig> = repo.pdfReading.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PdfReadingConfig())

    val readerThemeName: StateFlow<String> = combine(repo.readerThemeChoice, themes.observeAll()) { id, all ->
        all.firstOrNull { it.id == id }?.name ?: "Follows light and dark mode"
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    private val _storage = MutableStateFlow<StorageInfo?>(null)
    val storage: StateFlow<StorageInfo?> = _storage.asStateFlow()

    init {
        viewModelScope.launch {
            draft.filterNotNull().debounce(PERSIST_DELAY_MS).collect { repo.setGlassConfig(it) }
        }
        viewModelScope.launch { library.observeFiles().map { refreshStorage() }.collect {} }
    }

    fun onEvent(event: GlassEvent) {
        draft.value = GlassSettingsReducer.reduce(config.value, event)
    }

    fun setPdfMode(mode: PdfThemeMode) {
        viewModelScope.launch { repo.updatePdfReading { it.copy(mode = mode) } }
    }

    fun setPdfColors(background: Long? = null, text: Long? = null) {
        viewModelScope.launch {
            repo.updatePdfReading {
                it.copy(
                    mode = PdfThemeMode.CUSTOM,
                    customBackground = background ?: it.customBackground,
                    customText = text ?: it.customText,
                )
            }
        }
    }

    /** Clears temporary files but keeps the Quick Paste draft. */
    fun clearCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { StorageStats.clear(cacheDir, keep = setOf("paste")) }
            refreshStorage()
        }
    }

    /** Removes .aux/.log/.toc… from every LaTeX project (they are recreated on the next compile). */
    fun cleanLatexBuildFiles() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { StorageStats.deleteByExtension(latexRoot, LATEX_BUILD_EXTENSIONS) }
            refreshStorage()
        }
    }

    fun refresh() {
        viewModelScope.launch { refreshStorage() }
    }

    private suspend fun refreshStorage() {
        _storage.value = withContext(Dispatchers.IO) {
            StorageInfo(
                notes = StorageStats.countFiles(library.root),
                notesBytes = StorageStats.sizeOf(library.root),
                cacheBytes = StorageStats.sizeOf(cacheDir),
                latexProjects = latexRoot.listFiles { f -> f.isDirectory }?.size ?: 0,
                latexBytes = StorageStats.sizeOf(latexRoot),
            )
        }
    }

    companion object {
        const val PERSIST_DELAY_MS = 150L
        val LATEX_BUILD_EXTENSIONS = setOf("aux", "log", "toc", "out", "bbl", "blg", "nav", "snm", "lof", "lot", "fls", "synctex", "vrb", "xdv")
    }
}
