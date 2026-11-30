package dev.markforge.app

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.markforge.app.navigation.IncomingRoute
import dev.markforge.app.navigation.IntentRouter
import dev.markforge.core.data.repo.PasteInbox
import dev.markforge.core.data.repo.RecentFilesRepository
import dev.markforge.core.data.repo.SafFileRepository
import dev.markforge.core.data.repo.SettingsRepository
import dev.markforge.core.model.DocumentRef
import dev.markforge.core.model.GlassStyleConfig
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface AppEvent {
    data class OpenPreview(val ref: DocumentRef) : AppEvent
    data object GoToPaste : AppEvent
    data class Message(val text: String) : AppEvent
}

data class IncomingIntent(
    val action: String?,
    val dataUri: String?,
    val streamUri: String?,
    val mimeType: String?,
    val extraText: String?,
)

class AppViewModel(
    settings: SettingsRepository,
    private val recents: RecentFilesRepository,
    private val files: SafFileRepository,
    private val pasteInbox: PasteInbox,
) : ViewModel() {

    val glassConfig: StateFlow<GlassStyleConfig> =
        settings.glassConfig.stateIn(viewModelScope, SharingStarted.Eagerly, GlassStyleConfig())

    private val _events = Channel<AppEvent>(Channel.BUFFERED)
    val events: Flow<AppEvent> = _events.receiveAsFlow()

    /** A file picked in the system file picker. */
    fun openPicked(uri: Uri) {
        viewModelScope.launch {
            files.takeReadPermission(uri)
            val ref = runCatching { files.describe(uri) }.getOrNull()
            if (ref == null) {
                _events.send(AppEvent.Message("Couldn't read that file. Try opening it again from Files."))
                return@launch
            }
            recents.recordOpened(ref)
            _events.send(AppEvent.OpenPreview(ref))
        }
    }

    /** A VIEW or SEND intent from another app. */
    fun handleIncoming(intent: IncomingIntent) {
        viewModelScope.launch {
            val uriString = if (intent.action == IntentRouter.ACTION_SEND) intent.streamUri else intent.dataUri
            val described = uriString?.let { runCatching { files.describe(Uri.parse(it)) }.getOrNull() }
            val route = IntentRouter.route(
                intent.action, intent.dataUri, intent.streamUri, intent.mimeType, described?.displayName, intent.extraText,
            )
            when (route) {
                is IncomingRoute.OpenDocument -> {
                    val ref = (described ?: DocumentRef(route.uri, "Document", route.type)).copy(type = route.type)
                    recents.recordOpened(ref)
                    _events.send(AppEvent.OpenPreview(ref))
                }
                is IncomingRoute.PasteText -> {
                    pasteInbox.offer(route.text)
                    _events.send(AppEvent.GoToPaste)
                }
                is IncomingRoute.Unsupported ->
                    _events.send(AppEvent.Message("${route.name} isn't a Markdown, LaTeX, text or PDF file."))
                IncomingRoute.Ignore -> Unit
            }
        }
    }
}
