package dev.markforge.feature.markdown.paste

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The unsaved paste draft. Lives in memory and in the app's cache directory, so a temporary
 * read survives the app being killed, but nothing is written to the user's storage until they
 * choose Save. Clearing the paste box deletes it.
 */
class PasteDraftStore(cacheDir: File) {
    private val file = File(File(cacheDir, "paste"), "draft.md")
    private val _draft = MutableStateFlow(runCatching { if (file.exists()) file.readText() else "" }.getOrDefault(""))
    val draft: StateFlow<String> = _draft.asStateFlow()

    fun set(text: String) {
        _draft.value = text
    }

    suspend fun persist(text: String) = withContext(Dispatchers.IO) {
        runCatching {
            if (text.isEmpty()) {
                file.delete()
            } else {
                file.parentFile?.mkdirs()
                file.writeText(text)
            }
        }
    }

    suspend fun clear() {
        _draft.value = ""
        persist("")
    }
}
