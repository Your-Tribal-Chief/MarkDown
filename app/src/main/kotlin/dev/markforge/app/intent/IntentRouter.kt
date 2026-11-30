package dev.markforge.app.intent

import dev.markforge.core.model.DocumentType

/** What an incoming intent should do once the app is on screen. */
sealed interface IncomingAction {
    data class OpenDocument(val uri: String, val type: DocumentType) : IncomingAction
    data class PasteText(val text: String) : IncomingAction
    data class Unsupported(val reason: String) : IncomingAction
    data object None : IncomingAction
}

/**
 * Pure routing logic for VIEW/SEND intents. The activity extracts plain values
 * (so this stays testable on the JVM) and resolves the display name first.
 */
object IntentRouter {
    const val ACTION_VIEW = "android.intent.action.VIEW"
    const val ACTION_SEND = "android.intent.action.SEND"

    fun route(
        action: String?,
        dataUri: String?,
        streamUri: String?,
        mime: String?,
        displayName: String?,
        sharedText: String?,
    ): IncomingAction = when (action) {
        ACTION_VIEW -> openFile(dataUri, mime, displayName)
        ACTION_SEND -> when {
            streamUri != null -> openFile(streamUri, mime, displayName)
            !sharedText.isNullOrBlank() -> IncomingAction.PasteText(sharedText)
            else -> IncomingAction.Unsupported("Nothing was shared.")
        }
        else -> IncomingAction.None
    }

    private fun openFile(uri: String?, mime: String?, name: String?): IncomingAction {
        if (uri.isNullOrBlank()) return IncomingAction.Unsupported("The other app didn't include a file.")
        if (!uri.startsWith("content://")) {
            return IncomingAction.Unsupported("This file location isn't supported. Share it as a file instead.")
        }
        val type = DocumentType.resolve(name, mime)
        return if (type == DocumentType.UNKNOWN) {
            IncomingAction.Unsupported("MarkForge opens .md, .markdown, .txt, .tex, and .pdf files.")
        } else {
            IncomingAction.OpenDocument(uri, type)
        }
    }
}
