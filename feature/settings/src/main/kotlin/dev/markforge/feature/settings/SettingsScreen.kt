package dev.markforge.feature.settings

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.markforge.core.designsystem.component.GlassPillButton
import dev.markforge.core.designsystem.component.GlassSlider
import dev.markforge.core.designsystem.component.LargeTitle
import dev.markforge.core.designsystem.component.LiquidGlassCard
import dev.markforge.core.designsystem.component.SegmentedChoice
import dev.markforge.core.designsystem.component.TintSwatchRow
import dev.markforge.core.designsystem.theme.LocalGlassConfig
import dev.markforge.core.model.BackdropMode
import dev.markforge.core.model.DarkModePreference
import dev.markforge.core.model.GlassStyleConfig
import dev.markforge.core.model.UiStyle
import org.koin.androidx.compose.koinViewModel
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(contentPadding: PaddingValues, viewModel: SettingsViewModel = koinViewModel()) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    // Glass on this screen follows the sliders immediately; the rest of the app follows once saved.
    CompositionLocalProvider(LocalGlassConfig provides config) {
        SettingsContent(config, contentPadding, viewModel::onEvent)
    }
}

@Composable
internal fun SettingsContent(
    config: GlassStyleConfig,
    contentPadding: PaddingValues,
    onEvent: (GlassEvent) -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        LargeTitle("Settings", subtitle = "Changes apply as you drag.")

        Section("Interface style") {
            SegmentedChoice(
                options = UiStyle.entries,
                selected = config.uiStyle,
                label = {
                    when (it) {
                        UiStyle.LIQUID_GLASS -> "Liquid Glass"
                        UiStyle.MATERIAL_YOU -> "Material You"
                        UiStyle.MINIMAL_FLAT -> "Flat"
                    }
                },
                onSelect = { onEvent(GlassEvent.Style(it)) },
            )
            Spacer(Modifier.height(12.dp))
            SegmentedChoice(
                options = DarkModePreference.entries,
                selected = config.darkMode,
                label = {
                    when (it) {
                        DarkModePreference.SYSTEM -> "System"
                        DarkModePreference.LIGHT -> "Light"
                        DarkModePreference.DARK -> "Dark"
                    }
                },
                onSelect = { onEvent(GlassEvent.Appearance(it)) },
            )
        }

        if (config.uiStyle == UiStyle.LIQUID_GLASS) {
            Section("Glass") {
                GlassSlider(
                    label = "Blur",
                    value = config.blurRadiusDp,
                    range = GlassStyleConfig.BLUR_RANGE,
                    valueText = "${config.blurRadiusDp.roundToInt()} dp",
                    onValueChange = { onEvent(GlassEvent.Blur(it)) },
                )
                if (Build.VERSION.SDK_INT < 31) {
                    Text(
                        "Real blur needs Android 12 or later. On this phone glass uses a frosted fill instead.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                GlassSlider(
                    label = "Frost",
                    value = config.frost,
                    range = GlassStyleConfig.UNIT_RANGE,
                    valueText = "${(config.frost * 100).roundToInt()}%",
                    onValueChange = { onEvent(GlassEvent.Frost(it)) },
                )
                GlassSlider(
                    label = "Edge sheen",
                    value = config.specularSheen,
                    range = GlassStyleConfig.UNIT_RANGE,
                    valueText = "${(config.specularSheen * 100).roundToInt()}%",
                    onValueChange = { onEvent(GlassEvent.Sheen(it)) },
                )
                Spacer(Modifier.height(8.dp))
                Text("Tint", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(10.dp))
                TintSwatchRow(
                    swatches = GlassStyleConfig.TINT_SWATCHES,
                    selected = config.tintArgb,
                    onSelect = { onEvent(GlassEvent.Tint(it)) },
                )
            }
            Section("Backdrop") {
                SegmentedChoice(
                    options = BackdropMode.entries,
                    selected = config.backdrop,
                    label = {
                        when (it) {
                            BackdropMode.ANIMATED_MESH -> "Moving"
                            BackdropMode.STATIC_MESH -> "Still"
                            BackdropMode.PLAIN -> "Plain"
                        }
                    },
                    onSelect = { onEvent(GlassEvent.Backdrop(it)) },
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "The colored mesh behind the app is what the glass refracts. Moving stops automatically when system animations are off.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        GlassPillButton(
            text = "Reset appearance",
            onClick = { onEvent(GlassEvent.Reset) },
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Text(
            "MarkForge ${BuildInfo.VERSION_LABEL}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
        )
        LiquidGlassCard(Modifier.fillMaxWidth(), content = content)
    }
}

object BuildInfo {
    const val VERSION_LABEL = "0.1 (phase 1)"
}
