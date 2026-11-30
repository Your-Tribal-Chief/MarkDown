package dev.markforge.core.data.repo

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Holds text shared into the app ("Share → MarkForge") until the Paste screen picks it up. */
class PasteInbox {
    private val _pending = MutableStateFlow<String?>(null)
    val pending: StateFlow<String?> = _pending.asStateFlow()

    fun offer(text: String) {
        if (text.isNotBlank()) _pending.value = text
    }

    fun consume(): String? = _pending.value.also { _pending.value = null }
}
