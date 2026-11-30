package dev.markforge.feature.markdown.paste

/** Quick Paste editor state. Pure, so every transition is unit tested. */
data class PasteState(
    val text: String = "",
    /** Library file name once saved; null while the note only exists as a temporary draft. */
    val savedName: String? = null,
    /** True when the text changed after the last save. */
    val dirty: Boolean = false,
    val message: String? = null,
) {
    val canPreview: Boolean get() = text.isNotBlank()
    val canSave: Boolean get() = text.isNotBlank() && (savedName == null || dirty)
    val isTemporary: Boolean get() = savedName == null
}

sealed interface PasteAction {
    data class TextChanged(val text: String) : PasteAction
    data class Pasted(val clip: String?) : PasteAction
    data object Clear : PasteAction
    data class Saved(val fileName: String) : PasteAction
    data class Exported(val name: String) : PasteAction
    data class Failed(val reason: String) : PasteAction
    data object MessageShown : PasteAction
}

object PasteReducer {
    const val MAX_CHARS = 2_000_000

    fun reduce(state: PasteState, action: PasteAction): PasteState = when (action) {
        is PasteAction.TextChanged -> state.copy(
            text = action.text.take(MAX_CHARS),
            dirty = state.savedName != null && action.text != state.text || state.dirty,
        )
        is PasteAction.Pasted -> {
            val clip = action.clip
            when {
                clip.isNullOrBlank() -> state.copy(message = "The clipboard has no text to paste.")
                state.text.isBlank() -> state.copy(text = clip.take(MAX_CHARS), dirty = state.savedName != null)
                // Never overwrite what the user already has: append below it.
                else -> state.copy(
                    text = (state.text.trimEnd() + "\n\n" + clip).take(MAX_CHARS),
                    dirty = state.savedName != null,
                )
            }
        }
        PasteAction.Clear -> PasteState()
        is PasteAction.Saved -> state.copy(savedName = action.fileName, dirty = false, message = "Saved to Library as ${action.fileName}")
        is PasteAction.Exported -> state.copy(message = "Exported ${action.name}")
        is PasteAction.Failed -> state.copy(message = action.reason)
        PasteAction.MessageShown -> state.copy(message = null)
    }
}
