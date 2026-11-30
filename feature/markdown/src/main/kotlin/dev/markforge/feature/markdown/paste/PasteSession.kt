package dev.markforge.feature.markdown.paste

import android.net.Uri
import dev.markforge.core.data.repo.LibraryRepository
import dev.markforge.core.data.repo.PasteInbox
import dev.markforge.core.data.repo.RecentFilesRepository
import dev.markforge.core.data.repo.SafFileRepository
import dev.markforge.core.model.DocumentRef
import dev.markforge.core.model.DocumentType
import dev.markforge.feature.markdown.render.HeadingExtractor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * One Quick Paste session shared by the paste box and its preview, so "Save" in the reader and
 * the editor always agree. Text is mirrored into [PasteDraftStore] (cache only) as you type.
 */
@OptIn(FlowPreview::class)
class PasteSession(
    private val drafts: PasteDraftStore,
    private val inbox: PasteInbox,
    private val library: LibraryRepository,
    private val recents: RecentFilesRepository,
    private val files: SafFileRepository,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(PasteState(text = drafts.draft.value))
    val state: StateFlow<PasteState> = _state.asStateFlow()
    private val pendingPersist = MutableStateFlow<String?>(null)

    init {
        scope.launch { pendingPersist.filterNotNull().debounce(400).collect { drafts.persist(it) } }
        scope.launch {
            inbox.pending.filterNotNull().collect {
                inbox.consume()
                dispatch(PasteAction.Pasted(it))
            }
        }
    }

    fun dispatch(action: PasteAction) {
        val next = PasteReducer.reduce(_state.value, action)
        _state.value = next
        if (next.text != drafts.draft.value) {
            drafts.set(next.text)
            pendingPersist.value = next.text
        }
    }

    fun clear() {
        dispatch(PasteAction.Clear)
        scope.launch { drafts.clear() }
    }

    fun suggestedTitle(): String = HeadingExtractor.suggestTitle(_state.value.text)

    suspend fun saveToLibrary(title: String) {
        val text = _state.value.text
        if (text.isBlank()) return
        runCatching { library.saveMarkdown(title, text) }
            .onSuccess { file ->
                recents.recordOpened(DocumentRef(Uri.fromFile(file).toString(), file.name, DocumentType.MARKDOWN))
                dispatch(PasteAction.Saved(file.name))
            }
            .onFailure { dispatch(PasteAction.Failed("Couldn't save: ${it.message ?: "storage error"}")) }
    }

    suspend fun exportTo(uri: Uri) {
        runCatching {
            files.writeText(uri, _state.value.text)
            files.describe(uri).displayName
        }.onSuccess { dispatch(PasteAction.Exported(it)) }
            .onFailure { dispatch(PasteAction.Failed("Couldn't export: ${it.message ?: "storage error"}")) }
    }
}
