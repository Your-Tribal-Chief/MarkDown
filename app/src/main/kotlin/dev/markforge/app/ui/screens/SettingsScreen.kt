package dev.markforge.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.markforge.app.ui.ScreenChrome
import dev.markforge.core.data.settings.SettingsRepository
import dev.markforge.core.designsystem.glass.LiquidGlassCard
import dev.markforge.core.designsystem.theme.blurSupported
import dev.markforge.core.model.Backdrop
import dev.markforge.core.model.DarkMode
import dev.markforge.core.model.GlassStyleConfig
import dev.markforge.core.model.UiStyle
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

class SettingsViewModel(private val settings: SettingsRepository) : ViewModel() {
    val glass: StateFlow<GlassStyleConfig> =
        settings.glass.stateIn(viewModelScope, SharingStarted.Eagerly, GlassStyleConfig.Default)

    fun update(transform: (GlassStyleConfig) -> GlassStyleConfig) {
        viewModelScope.launch { settings.updateGlass(transform) }
    }
}

private val TintSwatches = listOf(0xFF5B8CFF, 0xFF34C3A8, 0xFFFF6FA3, 0xFFFFB238, 0xFF9B6CFF, 0xFF8E8E93)

@Composable
fun SettingsScreen(vm: SettingsViewModel = koinViewModel()) {
    val g by vm.glass.collectAsStateWithLifecycle()
    ScreenChrome(title = "Settings", subtitle = "Appearance")

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LiquidGlassCard(Modifier.fillMaxWidth()) {
            Label("Interface style")
            ChipRow(
                options = listOf(UiStyle.LIQUID_GLASS to "Liquid Glass", UiStyle.MATERIAL_YOU to "Material You", UiStyle.MINIMAL_FLAT to "Minimal"),
                selected = g.uiStyle,
                onSelect = { s -> vm.update { it.copy(uiStyle = s) } },
            )
            Label("Appearance")
            ChipRow(
                options = listOf(DarkMode.SYSTEM to "System", DarkMode.LIGHT to "Light", DarkMode.DARK to "Dark"),
                selected = g.darkMode,
                onSelect = { d -> vm.update { it.copy(darkMode = d) } },
            )
        }

        if (g.uiStyle == UiStyle.LIQUID_GLASS) {
            LiquidGlassCard(Modifier.fillMaxWidth()) {
                SliderRow("Blur", g.blurRadiusDp, 0f..GlassStyleConfig.MAX_BLUR, "${g.blurRadiusDp.toInt()} dp") { v ->
                    vm.update { it.copy(blurRadiusDp = v) }
                }
                if (!blurSupported) {
                    Text(
                        "Live blur needs Android 12 or newer. On this phone glass uses a frosted fill instead.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SliderRow("Frost", g.frost, 0f..1f, "${(g.frost * 100).toInt()}%") { v -> vm.update { it.copy(frost = v) } }
                SliderRow("Edge sheen", g.sheen, 0f..1f, "${(g.sheen * 100).toInt()}%") { v -> vm.update { it.copy(sheen = v) } }
                SliderRow("Tint strength", g.tintStrength, 0f..0.6f, "${(g.tintStrength * 100).toInt()}%") { v ->
                    vm.update { it.copy(tintStrength = v) }
                }
                Label("Tint")
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TintSwatches.forEach { argb ->
                        val selected = (g.tint and 0xFFFFFF) == (argb and 0xFFFFFF)
                        Box(
                            Modifier
                                .size(34.dp)
                                .background(Color(argb.toInt()), CircleShape)
                                .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.onSurface else Color.White.copy(alpha = 0.6f), CircleShape)
                                .semantics { contentDescription = "Tint ${"%06X".format(argb and 0xFFFFFF)}" }
                                .clickable { vm.update { it.copy(tint = argb) } },
                        )
                    }
                }
                Label("Backdrop")
                ChipRow(
                    options = listOf(Backdrop.MESH_ANIMATED to "Moving mesh", Backdrop.MESH_STATIC to "Still mesh", Backdrop.SOLID to "Solid"),
                    selected = g.backdrop,
                    onSelect = { b -> vm.update { it.copy(backdrop = b) } },
                )
            }
        }

        ComingNextCard(
            "Reading themes arrive with the readers",
            "Markdown presets, fonts, sizes, and line spacing come in Phase 2; PDF tints in Phase 3.",
        )
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(top = 8.dp, bottom = 6.dp),
    )
}

@Composable
private fun <T> ChipRow(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            FilterChip(selected = value == selected, onClick = { onSelect(value) }, label = { Text(label) })
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    onChange: (Float) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        Text(valueText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Slider(value = value.coerceIn(range), onValueChange = onChange, valueRange = range)
}
