package dev.markforge.feature.settings

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import dev.markforge.core.data.util.StorageStats
import dev.markforge.core.designsystem.component.GlassPillButton
import dev.markforge.core.designsystem.component.PdfThemeTile
import dev.markforge.core.designsystem.icon.MarkForgeIcons
import dev.markforge.core.designsystem.component.GlassSlider
import dev.markforge.core.designsystem.component.LargeTitle
import dev.markforge.core.designsystem.component.LiquidGlassCard
import dev.markforge.core.designsystem.component.SegmentedChoice
import dev.markforge.core.designsystem.component.TintSwatchRow
import dev.markforge.core.designsystem.theme.LocalGlassConfig
import dev.markforge.core.model.BackdropMode
import dev.markforge.core.model.DarkModePreference
import dev.markforge.core.model.GlassStyleConfig
import dev.markforge.core.model.PdfThemeMode
import dev.markforge.core.model.UiStyle
import org.koin.androidx.compose.koinViewModel
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    contentPadding: PaddingValues,
    onOpenThemeStudio: () -> Unit,
    viewModel: SettingsViewModel = koinViewModel(),
) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val pdf by viewModel.pdf.collectAsStateWithLifecycle()
    val themeName by viewModel.readerThemeName.collectAsStateWithLifecycle()
    val storage by viewModel.storage.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.refresh() }
    // Glass on this screen follows the sliders immediately; the rest of the app follows once saved.
    CompositionLocalProvider(LocalGlassConfig provides config) {
        SettingsContent(
            config = config,
            contentPadding = contentPadding,
            onEvent = viewModel::onEvent,
            extra = {
                Section("Reading") {
                    Text("Markdown theme", style = MaterialTheme.typography.titleSmall)
                    Text(themeName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                    GlassPillButton("Open Theme Studio", onOpenThemeStudio, icon = MarkForgeIcons.Palette, prominent = true)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Fonts (including বাংলা), size, spacing, width and every color, with a live preview.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Section("PDF") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PdfThemeMode.entries.forEach { mode ->
                            PdfThemeTile(pdf.copy(mode = mode), selected = pdf.mode == mode, onClick = { viewModel.setPdfMode(mode) }, modifier = Modifier.weight(1f))
                        }
                    }
                    if (pdf.mode == PdfThemeMode.CUSTOM) {
                        Spacer(Modifier.height(14.dp))
                        Text("Page color", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(8.dp))
                        TintSwatchRow(PDF_BACKGROUNDS, pdf.customBackground, { viewModel.setPdfColors(background = it) })
                        Spacer(Modifier.height(12.dp))
                        Text("Text color", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(8.dp))
                        TintSwatchRow(PDF_TEXTS, pdf.customText, { viewModel.setPdfColors(text = it) })
                    }
                }
                Section("LaTeX engine") {
                    Text("pdfTeX 1.40.25 and BibTeX from TeX Live 2023", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Compiled to WebAssembly (BusyTeX) and bundled inside the app with the TeX Live base, " +
                            "recommended, extra, science and font packages (trimmed to what pdfLaTeX uses), plus PGF/TikZ 3.1.10. It runs on this phone\u2019s CPU " +
                            "and never uses the internet. Packages that aren\u2019t bundled can be added per project: import the " +
                            ".sty or .cls file into the project folder.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val s = storage
                    if (s != null) {
                        Spacer(Modifier.height(10.dp))
                        StorageRow("Projects", "${s.latexProjects} (${StorageStats.format(s.latexBytes)})")
                        Spacer(Modifier.height(8.dp))
                        GlassPillButton("Remove build files", viewModel::cleanLatexBuildFiles, enabled = s.latexProjects > 0)
                    }
                }
                Section("Storage") {
                    val s = storage
                    if (s != null) {
                        StorageRow("Saved notes", "${s.notes} – ${StorageStats.format(s.notesBytes)}")
                        StorageRow("Temporary files", StorageStats.format(s.cacheBytes))
                        Spacer(Modifier.height(10.dp))
                        GlassPillButton("Clear temporary files", viewModel::clearCache, enabled = s.cacheBytes > 0)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Your Quick Paste draft is kept. Opened files are never copied, so they use no space here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
        )
    }
}

private val PDF_BACKGROUNDS = listOf(0xFF1F2A24L, 0xFF1B2433L, 0xFF2B2118L, 0xFF000000L, 0xFFEDF3E8L, 0xFFFFF7E6L)
private val PDF_TEXTS = listOf(0xFFE6EFE0L, 0xFFDCE6F5L, 0xFFF1DFC4L, 0xFF9EF0A8L, 0xFF1F2A1CL, 0xFF3A2A12L)

@Composable
private fun StorageRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun SettingsContent(
    config: GlassStyleConfig,
    contentPadding: PaddingValues,
    onEvent: (GlassEvent) -> Unit,
    extra: @Composable () -> Unit = {},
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
                    label = "Lens refraction",
                    value = config.refraction,
                    range = GlassStyleConfig.UNIT_RANGE,
                    valueText = if (Build.VERSION.SDK_INT >= 33) "${(config.refraction * 100).roundToInt()}%" else "Android 13+",
                    onValueChange = { onEvent(GlassEvent.Refraction(it)) },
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

        extra()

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
    const val VERSION_LABEL = "0.5.0"
}
