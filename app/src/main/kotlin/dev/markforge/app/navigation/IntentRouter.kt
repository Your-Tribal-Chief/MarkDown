package dev.markforge.app.navigation

import dev.markforge.core.model.DocumentType

sealed interface IncomingRoute {
    data class OpenDocument(val uri: String, val type: DocumentType) : IncomingRoute
    data class PasteText(val text: String) : IncomingRoute
    data class Unsupported(val name: String) : IncomingRoute
    data object Ignore : IncomingRoute
}

/**
 * Decides what to do with an incoming VIEW / SEND intent. Pure Kotlin (strings in, route out)
 * so it can be tested without Android.
 */
object IntentRouter {
    const val ACTION_VIEW = "android.intent.action.VIEW"
    const val ACTION_SEND = "android.intent.action.SEND"
    const val MAX_SHARED_TEXT = 2_000_000

    fun route(
        action: String?,
        dataUri: String?,
        streamUri: String?,
        mimeType: String?,
        displayName: String?,
        extraText: String?,
    ): IncomingRoute = when (action) {
        ACTION_VIEW -> dataUri?.let { open(it, mimeType, displayName) } ?: IncomingRoute.Ignore
        ACTION_SEND -> when {
            streamUri != null -> open(streamUri, mimeType, displayName)
            !extraText.isNullOrBlank() -> IncomingRoute.PasteText(extraText.take(MAX_SHARED_TEXT))
            else -> IncomingRoute.Ignore
        }
        else -> IncomingRoute.Ignore
    }

    private fun open(uri: String, mimeType: String?, displayName: String?): IncomingRoute {
        val type = DocumentType.resolve(mimeType, displayName)
        return when {
            type != DocumentType.UNKNOWN -> IncomingRoute.OpenDocument(uri, type)
            // A text/* file with an unfamiliar extension (e.g. .log) is still readable as text.
            mimeType?.startsWith("text/") == true -> IncomingRoute.OpenDocument(uri, DocumentType.TEXT)
            else -> IncomingRoute.Unsupported(displayName ?: "This file")
        }
    }
}
