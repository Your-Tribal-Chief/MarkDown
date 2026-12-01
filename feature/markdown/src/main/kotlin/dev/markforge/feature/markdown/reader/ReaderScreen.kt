package dev.markforge.feature.markdown.reader

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.markforge.core.designsystem.component.GlassPillButton
import dev.markforge.core.designsystem.component.LiquidGlassCard
import dev.markforge.core.designsystem.component.LiquidGlassSurface
import dev.markforge.core.designsystem.icon.MarkForgeIcons
import dev.markforge.core.designsystem.theme.LocalGlassIsDark
import dev.markforge.core.designsystem.component.GlassToolbarIcon
import dev.markforge.core.designsystem.component.LiquidGlassTopBar
import dev.markforge.core.designsystem.glass.LocalGlassBackdrop
import dev.markforge.core.designsystem.theme.MarkForgeFonts
import dev.markforge.core.model.ReaderTheme
import dev.markforge.core.model.ReaderThemePresets
import dev.markforge.feature.markdown.paste.PasteAction
import dev.markforge.feature.markdown.paste.PasteSession
import dev.markforge.feature.markdown.render.ReaderStyles
import dev.markforge.feature.markdown.render.Toc
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf

private enum class Sheet { NONE, CONTENTS, THEMES }

/**
 * Full-screen reader for Markdown files and for the Quick Paste draft ("temporary read mode").
 * The glass top bar floats over the page and refracts it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    source: ReaderSource,
    onBack: () -> Unit,
    viewModel: ReaderViewModel = koinViewModel(key = source.key, parameters = { parametersOf(source) }),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val isPaste = source is ReaderSource.PasteDraft
    val session: PasteSession? = if (isPaste) koinInject() else null
    val pasteState = session?.state?.collectAsStateWithLifecycle()?.value

    val dark = LocalGlassIsDark.current
    val theme: ReaderTheme = state.theme ?: if (dark) ReaderThemePresets.GlassDark else ReaderThemePresets.GlassLight
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val style = remember(theme, state.lineNumbers, statusTop, navBottom) {
        ReaderStyles.from(theme, state.lineNumbers, (statusTop + 76.dp).value.toInt(), navBottom.value.toInt())
    }
    val styleJson = remember(style) { ReaderStyles.styleJson(style) }
    val payloadJson = remember(state.document) { state.document?.let { ReaderStyles.payloadJson(it, style, softBreaks = isPaste) } }

    val controller = remember { ReaderController() }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var progress by remember { mutableFloatStateOf(0f) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var findCurrent by remember { mutableIntStateOf(0) }
    var findTotal by remember { mutableIntStateOf(0) }
    var sheet by remember { mutableStateOf(Sheet.NONE) }
    var menuOpen by remember { mutableStateOf(false) }
    var saveDialog by remember { mutableStateOf(false) }

    val exportMd = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        if (uri != null && session != null) scope.launch { session.exportTo(uri) }
    }

    LaunchedEffect(pasteState?.message) {
        val msg = pasteState?.message ?: return@LaunchedEffect
        snackbar.showSnackbar(msg)
        session?.dispatch(PasteAction.MessageShown)
    }

    Box(Modifier.fillMaxSize().background(Color(theme.colors.background))) {
        if (payloadJson != null) {
            MarkdownWebView(
                payloadJson = payloadJson,
                styleJson = styleJson,
                backgroundArgb = Color(theme.colors.background).toArgb(),
                controller = controller,
                onRendered = viewModel::onRendered,
                onScrollProgress = { progress = it },
                onFindResult = { c, t ->
                    findCurrent = c
                    findTotal = t
                },
                onCodeCopied = {
                    // Android 13+ shows its own clipboard confirmation.
                    if (Build.VERSION.SDK_INT < 33) scope.launch { snackbar.showSnackbar("Code copied") }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        when {
            state.error != null -> ErrorState(state.error!!, onBack, Modifier.align(Alignment.Center))
            // Rendering itself takes milliseconds (math typesets in afterwards); only reading the file is slow.
            state.loading ->
                CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color(theme.colors.accent))
        }

        // Floating glass chrome. It can't capture the WebView behind it, so it takes its
        // darkness from the reading theme and uses the frosted material.
        androidx.compose.runtime.CompositionLocalProvider(LocalGlassBackdrop provides null, LocalGlassIsDark provides theme.isDark) {
            val ink = if (theme.isDark) Color(0xFFF2F2F7) else Color(0xFF111114)
            androidx.compose.material3.MaterialTheme(
                colorScheme = androidx.compose.material3.MaterialTheme.colorScheme.copy(onSurface = ink, onSurfaceVariant = ink.copy(alpha = 0.62f)),
            ) {
                Column(Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
                    if (searching) {
                        LiquidGlassSurface(
                            modifier = Modifier.statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().height(52.dp),
                            shape = RoundedCornerShape(26.dp),
                            elevation = 6.dp,
                            role = null,
                        ) {
                            Row(Modifier.fillMaxSize().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                SearchBar(
                                    query = query,
                                    onQuery = {
                                        query = it
                                        controller.find(it)
                                    },
                                    current = findCurrent,
                                    total = findTotal,
                                    onNext = { controller.findNext(true) },
                                    onPrevious = { controller.findNext(false) },
                                    onClose = {
                                        searching = false
                                        query = ""
                                        controller.clearFind()
                                        findTotal = 0
                                    },
                                )
                            }
                        }
                    } else {
                        val sub = when {
                            isPaste && pasteState?.isTemporary == true -> "Temporary, not saved"
                            isPaste && pasteState?.dirty == true -> "Edited since saving"
                            state.info != null -> readingTime(state.info!!.words)
                            else -> null
                        }
                        LiquidGlassTopBar(
                            title = state.title.ifBlank { if (isPaste) "Preview" else "Document" },
                            subtitle = sub,
                            onBack = onBack,
                            edgeColor = Color(theme.colors.background),
                        ) {
                            if (isPaste && pasteState?.canSave == true) {
                                TextButton(onClick = { saveDialog = true }) {
                                    Text("Save", fontWeight = FontWeight.SemiBold, color = Color(theme.colors.accent))
                                }
                            }
                            GlassToolbarIcon(MarkForgeIcons.Search, "Find in document", { searching = true })
                            GlassToolbarIcon(MarkForgeIcons.Contents, "Contents", { sheet = Sheet.CONTENTS })
                            Box {
                                GlassToolbarIcon(MarkForgeIcons.More, "More options", { menuOpen = true })
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Reading theme") },
                                        leadingIcon = { Icon(MarkForgeIcons.Palette, null) },
                                        onClick = {
                                            menuOpen = false
                                            sheet = Sheet.THEMES
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Export as PDF") },
                                        leadingIcon = { Icon(MarkForgeIcons.Document, null) },
                                        onClick = {
                                            menuOpen = false
                                            if (!controller.exportPdf(context, state.title)) {
                                                scope.launch { snackbar.showSnackbar("Printing isn't available on this device.") }
                                            }
                                        },
                                    )
                                    if (isPaste) {
                                        DropdownMenuItem(
                                            text = { Text("Export .md to a folder") },
                                            leadingIcon = { Icon(MarkForgeIcons.FolderOpen, null) },
                                            onClick = {
                                                menuOpen = false
                                                exportMd.launch(fileNameFor(session?.suggestedTitle().orEmpty()))
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    // Reading progress
                    Box(Modifier.padding(horizontal = 34.dp).fillMaxWidth().height(2.dp)) {
                        Box(
                            Modifier.fillMaxWidth(progress).height(2.dp).clip(CircleShape)
                                .background(Color(theme.colors.accent).copy(alpha = 0.8f)),
                        )
                    }
                }
            }
        }

        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 12.dp))
    }

    when (sheet) {
        Sheet.CONTENTS -> ModalBottomSheet(onDismissRequest = { sheet = Sheet.NONE }) {
            ContentsSheet(state) { id ->
                sheet = Sheet.NONE
                controller.scrollToHeading(id)
            }
        }
        Sheet.THEMES -> ModalBottomSheet(onDismissRequest = { sheet = Sheet.NONE }) {
            ThemeSheet(
                themes = state.themes,
                selectedId = theme.id,
                lineNumbers = state.lineNumbers,
                onSelect = viewModel::selectTheme,
                onLineNumbers = viewModel::setLineNumbers,
            )
        }
        Sheet.NONE -> Unit
    }

    if (saveDialog && session != null) {
        var name by remember { mutableStateOf(session.suggestedTitle()) }
        AlertDialog(
            onDismissRequest = { saveDialog = false },
            title = { Text("Save to Library") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("File name") },
                    suffix = { Text(".md") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        saveDialog = false
                        scope.launch { session.saveToLibrary(name) }
                    },
                    enabled = name.isNotBlank(),
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { saveDialog = false }) { Text("Cancel") } },
        )
    }
}

private fun fileNameFor(title: String): String =
    title.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifBlank { "note" }.take(60) + ".md"

private fun readingTime(words: Int): String {
    val minutes = (words / 220).coerceAtLeast(1)
    return "$minutes min read"
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.SearchBar(
    query: String,
    onQuery: (String) -> Unit,
    current: Int,
    total: Int,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onClose: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    IconButton(onClick = onClose) { Icon(MarkForgeIcons.Close, contentDescription = "Close search") }
    Box(Modifier.weight(1f)) {
        if (query.isEmpty()) {
            Text("Find in document", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        BasicTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onNext() }),
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
        )
    }
    if (query.isNotEmpty()) {
        Text(
            if (total == 0) "No matches" else "$current of $total",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    IconButton(onClick = onPrevious, enabled = total > 0) { Icon(MarkForgeIcons.ChevronUp, contentDescription = "Previous match") }
    IconButton(onClick = onNext, enabled = total > 0) { Icon(MarkForgeIcons.ChevronDown, contentDescription = "Next match") }
}

@Composable
private fun ContentsSheet(state: ReaderUiState, onJump: (String) -> Unit) {
    val items = remember(state.info) { Toc.layout(state.info?.toc.orEmpty()) }
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Text("Contents", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        if (items.isEmpty()) {
            Text(
                "This document has no headings.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
        }
        LazyColumn {
            items(items, key = { it.entry.id }) { item ->
                Text(
                    item.entry.text,
                    style = if (item.depth == 0) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onJump(item.entry.id) }
                        .padding(start = (24 + item.depth * 16).dp, end = 24.dp, top = 10.dp, bottom = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun ThemeSheet(
    themes: List<ReaderTheme>,
    selectedId: String,
    lineNumbers: Boolean,
    onSelect: (String) -> Unit,
    onLineNumbers: (Boolean) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Reading theme", style = MaterialTheme.typography.titleLarge)
        themes.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { t ->
                    ThemeTile(t, selected = t.id == selectedId, onClick = { onSelect(t.id) }, modifier = Modifier.weight(1f))
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Line numbers in code", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(checked = lineNumbers, onCheckedChange = onLineNumbers)
        }
        Text(
            "Fonts, sizes and your own themes come with the Theme Studio in Settings.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ThemeTile(theme: ReaderTheme, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .clip(shape)
            .background(Color(theme.colors.background))
            .border(if (selected) 2.5.dp else 1.dp, if (selected) Color(theme.colors.accent) else Color(0x33808080), shape)
            .clickable(onClickLabel = "Use ${theme.name}", onClick = onClick)
            .padding(14.dp),
    ) {
        Text(
            "Aa",
            color = Color(theme.colors.heading),
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = MarkForgeFonts.forReader(theme.typography.font),
        )
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(Color(theme.colors.accent)))
            Spacer(Modifier.width(6.dp))
            Text(theme.name, color = Color(theme.colors.text), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ErrorState(message: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    LiquidGlassCard(modifier.padding(24.dp).fillMaxWidth(), contentPadding = PaddingValues(20.dp)) {
        Text("Can't open this document", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(14.dp))
        GlassPillButton("Go back", onBack)
    }
}
