package dev.markforge.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.markforge.app.intent.IncomingAction
import dev.markforge.core.data.settings.SettingsRepository
import dev.markforge.core.model.GlassStyleConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn

class MainViewModel(settings: SettingsRepository) : ViewModel() {
    val glass: StateFlow<GlassStyleConfig> =
        settings.glass.stateIn(viewModelScope, SharingStarted.Eagerly, GlassStyleConfig.Default)

    private val _incoming = MutableStateFlow<IncomingAction>(IncomingAction.None)
    val incoming: StateFlow<IncomingAction> = _incoming.asStateFlow()

    fun onIncoming(action: IncomingAction) {
        if (action != IncomingAction.None) _incoming.value = action
    }

    fun consumeIncoming() {
        _incoming.value = IncomingAction.None
    }
}
