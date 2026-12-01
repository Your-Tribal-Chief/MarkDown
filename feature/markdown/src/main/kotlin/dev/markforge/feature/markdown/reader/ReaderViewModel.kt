package dev.markforge.feature.markdown.reader

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.markforge.core.data.repo.CustomThemeRepository
import dev.markforge.core.data.repo.SafFileRepository
import dev.markforge.core.data.repo.SettingsRepository
import dev.markforge.core.model.ReaderTheme
import dev.markforge.core.model.ReaderThemePresets
import dev.markforge.feature.markdown.paste.PasteDraftStore
import dev.markforge.feature.markdown.render.HeadingExtractor
import dev.markforge.feature.markdown.render.MathNormalizer
import dev.markforge.feature.markdown.render.NormalizedMarkdown
import dev.markforge.feature.markdown.render.RenderInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ReaderSource {
    val key: String

    data class Document(val uri: String) : ReaderSource {
        override val key: String get() = "doc:$uri"
    }

    /** The unsaved Quick Paste draft ("temporary read mode"). */
    data object PasteDraft : ReaderSource {
        override val key: String = "paste"
    }
}

data class ReaderUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val title: String = "",
    val document: NormalizedMarkdown? = null,
    /** Null until the user picks a theme; the screen then follows light/dark. */
    val theme: ReaderTheme? = null,
    val themes: List<ReaderTheme> = ReaderThemePresets.all,
    val lineNumbers: Boolean = false,
    val info: RenderInfo? = null,
)

private data class Content(
    val loading: Boolean = true,
    val error: String? = null,
    val title: String = "",
    val document: NormalizedMarkdown? = null,
    val info: RenderInfo? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModel(
    private val source: ReaderSource,
    private val files: SafFileRepository,
    private val drafts: PasteDraftStore,
    private val settings: SettingsRepository,
    private val themes: CustomThemeRepository,
) : ViewModel() {

    private val content = MutableStateFlow(Content())

    val state: StateFlow<ReaderUiState> = combine(
        content,
        settings.readerThemeChoice.mapLatest { id -> id?.let { themes.find(it) } },
        themes.observeAll(),
        settings.codeLineNumbers,
    ) { c, theme, all, lines ->
        ReaderUiState(c.loading, c.error, c.title, c.document, theme, all, lines, c.info)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReaderUiState())

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            content.update { it.copy(loading = true, error = null) }
            runCatching {
                when (source) {
                    is ReaderSource.Document -> {
                        val uri = Uri.parse(source.uri)
                        files.describe(uri).displayName to files.readText(uri)
                    }
                    ReaderSource.PasteDraft -> drafts.draft.value.let { HeadingExtractor.suggestTitle(it) to it }
                }
            }.onSuccess { (title, text) ->
                val normalized = withContext(Dispatchers.Default) { MathNormalizer.normalize(text) }
                content.update { it.copy(loading = false, title = title, document = normalized) }
            }.onFailure { e ->
                content.update {
                    it.copy(loading = false, error = e.message ?: "MarkForge can no longer read this file. Open it again from Files.")
                }
            }
        }
    }

    fun onRendered(info: RenderInfo) {
        content.update { it.copy(info = info) }
        android.util.Log.i("MarkForgeReader", "state updated: info=${content.value.info != null}")
    }

    fun selectTheme(id: String) {
        viewModelScope.launch { settings.setReaderThemeId(id) }
    }

    fun setLineNumbers(on: Boolean) {
        viewModelScope.launch { settings.setCodeLineNumbers(on) }
    }
}
