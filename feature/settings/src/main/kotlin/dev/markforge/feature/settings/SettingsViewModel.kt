package dev.markforge.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.markforge.core.data.repo.SettingsRepository
import dev.markforge.core.model.GlassStyleConfig
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Slider drags update [config] instantly (live preview); the value is written to DataStore
 * after the finger settles, so dragging doesn't hammer the disk.
 */
@OptIn(FlowPreview::class)
class SettingsViewModel(private val repo: SettingsRepository) : ViewModel() {
    private val draft = MutableStateFlow<GlassStyleConfig?>(null)

    val config: StateFlow<GlassStyleConfig> = combine(repo.glassConfig, draft) { stored, d -> d ?: stored }
        .stateIn(viewModelScope, SharingStarted.Eagerly, GlassStyleConfig())

    init {
        viewModelScope.launch {
            draft.filterNotNull().debounce(PERSIST_DELAY_MS).collect { repo.setGlassConfig(it) }
        }
    }

    fun onEvent(event: GlassEvent) {
        draft.value = GlassSettingsReducer.reduce(config.value, event)
    }

    companion object {
        const val PERSIST_DELAY_MS = 150L
    }
}
