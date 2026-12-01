package dev.markforge.feature.settings.studio

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.markforge.core.data.repo.CustomThemeRepository
import dev.markforge.core.data.repo.SettingsRepository
import dev.markforge.core.model.ReaderTheme
import dev.markforge.core.model.ReaderThemePresets
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ThemeStudioViewModel(
    private val settings: SettingsRepository,
    private val repo: CustomThemeRepository,
) : ViewModel() {
    val themes: StateFlow<List<ReaderTheme>> =
        repo.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReaderThemePresets.all)
    val selectedId: StateFlow<String?> =
        settings.readerThemeChoice.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _draft = MutableStateFlow(ThemeEditor.draftOf(ReaderThemePresets.GlassLight))
    val draft: StateFlow<ThemeDraft> = _draft.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        viewModelScope.launch {
            val id = settings.readerThemeChoice.first()
            val theme = id?.let { repo.find(it) } ?: ReaderThemePresets.GlassLight
            _draft.value = ThemeEditor.draftOf(theme)
        }
    }

    fun edit(e: ThemeEdit) {
        _draft.value = ThemeEditor.reduce(_draft.value, e)
    }

    fun select(theme: ReaderTheme) {
        _draft.value = ThemeEditor.draftOf(theme)
        viewModelScope.launch { settings.setReaderThemeId(theme.id) }
    }

    fun save(asNew: Boolean) {
        val d = _draft.value
        if (!ThemeEditor.canSave(d)) return
        viewModelScope.launch {
            val saved = repo.save(ThemeEditor.toTheme(d, asNew))
            settings.setReaderThemeId(saved.id)
            _draft.value = ThemeEditor.draftOf(saved)
            _message.value = "Saved \u201c${saved.name}\u201d and switched the reader to it."
        }
    }

    fun delete(theme: ReaderTheme) {
        if (theme.builtIn) return
        viewModelScope.launch {
            repo.delete(theme.id)
            if (settings.readerThemeChoice.first() == theme.id) {
                settings.setReaderThemeId(ReaderThemePresets.GlassLight.id)
                _draft.value = ThemeEditor.draftOf(ReaderThemePresets.GlassLight)
            }
            _message.value = "Deleted \u201c${theme.name}\u201d."
        }
    }

    fun messageShown() {
        _message.value = null
    }
}
