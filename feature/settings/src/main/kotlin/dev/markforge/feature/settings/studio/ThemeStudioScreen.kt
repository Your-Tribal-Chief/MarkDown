package dev.markforge.feature.settings.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.markforge.core.designsystem.component.GlassPillButton
import dev.markforge.core.designsystem.component.GlassSlider
import dev.markforge.core.designsystem.component.LiquidGlassCard
import dev.markforge.core.designsystem.component.LiquidGlassTopBar
import dev.markforge.core.designsystem.component.TintSwatchRow
import dev.markforge.core.designsystem.icon.MarkForgeIcons
import dev.markforge.core.designsystem.theme.MarkForgeFonts
import dev.markforge.core.model.CodeTheme
import dev.markforge.core.model.ReaderFont
import dev.markforge.core.model.ReaderTheme
import dev.markforge.core.model.ReaderTypography
import kotlinx.coroutines.delay
import org.koin.androidx.compose.koinViewModel
import kotlin.math.roundToInt

private val SWATCHES: Map<ColorRole, List<Long>> = mapOf(
    ColorRole.BACKGROUND to listOf(0xFFFFFFFFL, 0xFFF5F7FBL, 0xFFF4ECD8L, 0xFFEAF2E6L, 0xFF282A36L, 0xFF0F1115L),
    ColorRole.TEXT to listOf(0xFF111111L, 0xFF1C1C1EL, 0xFF3B2F25L, 0xFFD8DEE9L, 0xFFE9EAF0L, 0xFFF8F8F2L),
    ColorRole.HEADING to listOf(0xFF000000L, 0xFF0B0B0FL, 0xFF2A1F17L, 0xFF7A1F1FL, 0xFFFFFFFFL, 0xFFFF79C6L),
    ColorRole.ACCENT to listOf(0xFF0060CCL, 0xFF0969DAL, 0xFF8A4B14L, 0xFF1A7F37L, 0xFF64B5FFL, 0xFFBD93F9L),
    ColorRole.CODE_BACKGROUND to listOf(0xFFF6F8FAL, 0xFFE9EDF5L, 0xFFEADFC4L, 0xFF3B4252L, 0xFF1B1E26L, 0xFF21222CL),
)

private fun fontLabel(f: ReaderFont) = when (f) {
    ReaderFont.SYSTEM_SANS -> "Sans"
    ReaderFont.SERIF -> "Serif"
    ReaderFont.EDITORIAL -> "Editorial"
    ReaderFont.JETBRAINS_MONO -> "Mono"
    ReaderFont.NOTO_SANS_BENGALI -> "বাংলা"
}

private fun codeLabel(c: CodeTheme) = when (c) {
    CodeTheme.GITHUB_LIGHT -> "GitHub"
    CodeTheme.GITHUB_DARK -> "GitHub Dark"
    CodeTheme.NORD -> "Nord"
    CodeTheme.DRACULA -> "Dracula"
    CodeTheme.SOLARIZED_LIGHT -> "Solarized"
}

@Composable
fun ThemeStudioScreen(onBack: () -> Unit, viewModel: ThemeStudioViewModel = koinViewModel()) {
    val themes by viewModel.themes.collectAsStateWithLifecycle()
    val selectedId by viewModel.selectedId.collectAsStateWithLifecycle()
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    LaunchedEffect(message) {
        if (message != null) {
            delay(3500)
            viewModel.messageShown()
        }
    }

    Column(Modifier.fillMaxSize()) {
        LiquidGlassTopBar(
            title = "Theme Studio",
            navigation = { IconButton(onClick = onBack) { Icon(MarkForgeIcons.Back, contentDescription = "Back") } },
        )
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding().padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Section("Reading themes") {
                themes.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                        row.forEach { t ->
                            ThemeTile(
                                theme = t,
                                selected = t.id == selectedId,
                                onClick = { viewModel.select(t) },
                                onDelete = if (!t.builtIn) ({ viewModel.delete(t) }) else null,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            Column(Modifier.padding(horizontal = 16.dp)) {
                ReaderPreview(draft)
                Text(
                    "Preview of the reader. Math, code highlighting and diagrams follow these colors in documents.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp, start = 4.dp),
                )
                ThemeEditor.issues(draft).filterNot { it is ThemeIssue.BlankName }.forEach {
                    Text(it.message, style = MaterialTheme.typography.bodySmall, color = Color(0xFFD9822B), modifier = Modifier.padding(top = 4.dp, start = 4.dp))
                }
            }

            Section("Text") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReaderFont.entries.forEach { f ->
                        FilterChip(
                            selected = draft.typography.font == f,
                            onClick = { viewModel.edit(ThemeEdit.Font(f)) },
                            label = { Text(fontLabel(f), fontFamily = MarkForgeFonts.forReader(f)) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                val t = draft.typography
                GlassSlider("Size", t.fontSizeSp, ReaderTypography.FONT_SIZE_RANGE, "${t.fontSizeSp.roundToInt()} sp", { viewModel.edit(ThemeEdit.Size(it)) })
                GlassSlider("Line height", t.lineHeight, ReaderTypography.LINE_HEIGHT_RANGE, "%.2f×".format(t.lineHeight), { viewModel.edit(ThemeEdit.LineHeight(it)) })
                GlassSlider("Paragraph spacing", t.paragraphSpacingEm, ReaderTypography.PARAGRAPH_RANGE, "%.1f em".format(t.paragraphSpacingEm), { viewModel.edit(ThemeEdit.Paragraph(it)) })
                GlassSlider("Text width", t.maxWidthDp, ReaderTypography.MAX_WIDTH_RANGE, "${t.maxWidthDp.roundToInt()} dp", { viewModel.edit(ThemeEdit.MaxWidth(it)) })
                GlassSlider("Side margins", t.horizontalMarginDp, ReaderTypography.MARGIN_RANGE, "${t.horizontalMarginDp.roundToInt()} dp", { viewModel.edit(ThemeEdit.Margin(it)) })
            }

            Section("Colors") {
                ColorRole.entries.forEach { role ->
                    ColorField(role, draft.color(role)) { viewModel.edit(ThemeEdit.SetColor(role, it)) }
                    Spacer(Modifier.height(14.dp))
                }
            }

            Section("Code blocks") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CodeTheme.entries.forEach { c ->
                        FilterChip(selected = draft.codeTheme == c, onClick = { viewModel.edit(ThemeEdit.Code(c)) }, label = { Text(codeLabel(c)) })
                    }
                }
            }

            Section("Save") {
                OutlinedTextField(
                    value = draft.name,
                    onValueChange = { viewModel.edit(ThemeEdit.Name(it)) },
                    label = { Text("Theme name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassPillButton("Save as new theme", { viewModel.save(asNew = true) }, prominent = true, enabled = ThemeEditor.canSave(draft))
                    if (draft.sourceIsCustom) {
                        GlassPillButton("Update", { viewModel.save(asNew = false) }, enabled = ThemeEditor.canSave(draft))
                    }
                }
                message?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp, bottom = 8.dp))
        LiquidGlassCard(Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
private fun ThemeTile(theme: ReaderTheme, selected: Boolean, onClick: () -> Unit, onDelete: (() -> Unit)?, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Column(modifier) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Color(theme.colors.background))
                .border(if (selected) 2.5.dp else 1.dp, if (selected) Color(theme.colors.accent) else Color(0x33808080), shape)
                .clickable(role = Role.RadioButton, onClickLabel = "Use ${theme.name}", onClick = onClick)
                .padding(12.dp),
        ) {
            Text("Aa", color = Color(theme.colors.heading), fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = MarkForgeFonts.forReader(theme.typography.font))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(Color(theme.colors.accent)))
                Spacer(Modifier.width(6.dp))
                Text(theme.name, color = Color(theme.colors.text), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (onDelete != null && selected) {
            TextButton(onClick = onDelete) { Text("Delete") }
        }
    }
}

@Composable
private fun ColorField(role: ColorRole, color: Long, onColor: (Long) -> Unit) {
    var hex by remember(color) { mutableStateOf(ColorHex.format(color)) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(22.dp).clip(CircleShape).background(Color(color)).border(1.dp, Color(0x55808080), CircleShape))
        Spacer(Modifier.width(10.dp))
        Text(role.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        OutlinedTextField(
            value = hex,
            onValueChange = {
                hex = it.take(9)
                ColorHex.parse(it)?.let(onColor)
            },
            singleLine = true,
            isError = ColorHex.parse(hex) == null,
            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = MarkForgeFonts.Mono),
            modifier = Modifier.width(128.dp),
        )
    }
    Spacer(Modifier.height(8.dp))
    TintSwatchRow(swatches = SWATCHES.getValue(role), selected = color, onSelect = onColor)
}

@Composable
private fun ReaderPreview(d: ThemeDraft) {
    val font = MarkForgeFonts.forReader(d.typography.font)
    val size = d.typography.fontSizeSp
    val para = (size * d.typography.paragraphSpacingEm).dp
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color(d.colors.background))
            .border(1.dp, Color(0x22808080), RoundedCornerShape(20.dp))
            .padding(horizontal = d.typography.horizontalMarginDp.coerceAtMost(36f).dp, vertical = 18.dp),
    ) {
        Text("The Fourier transform", color = Color(d.colors.heading), fontFamily = font, fontWeight = FontWeight.Bold, fontSize = (size * 1.4f).sp, lineHeight = (size * 1.8f).sp)
        Spacer(Modifier.height(para))
        Text(
            buildAnnotatedString {
                append("Any periodic signal is a sum of sines; the ")
                withStyle(SpanStyle(color = Color(d.colors.accent), textDecoration = TextDecoration.Underline)) { append("derivation") }
                append(" follows. ফুরিয়ার রূপান্তর সংকেতকে কম্পাঙ্কে ভাঙে।")
            },
            color = Color(d.colors.text),
            fontFamily = font,
            fontSize = size.sp,
            lineHeight = (size * d.typography.lineHeight).sp,
        )
        Spacer(Modifier.height(para))
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(d.colors.codeBackground)).padding(12.dp)) {
            Text("X[k] = Σ x[n] · e^(−2πikn/N)", color = Color(d.colors.text), fontFamily = MarkForgeFonts.Mono, fontSize = (size * 0.82f).sp)
        }
    }
}
