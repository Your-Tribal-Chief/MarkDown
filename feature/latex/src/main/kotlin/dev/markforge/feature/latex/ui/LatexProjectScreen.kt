package dev.markforge.feature.latex.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.markforge.core.designsystem.component.GlassPillButton
import dev.markforge.core.designsystem.component.LiquidGlassCard
import dev.markforge.core.designsystem.component.LiquidGlassSurface
import dev.markforge.core.designsystem.component.SegmentedChoice
import dev.markforge.core.designsystem.icon.MarkForgeIcons
import dev.markforge.core.designsystem.theme.MarkForgeFonts
import dev.markforge.core.model.CompileError
import dev.markforge.core.model.LatexFile
import dev.markforge.core.model.LatexFileKind
import dev.markforge.core.model.Severity
import dev.markforge.feature.latex.editor.Snippets
import dev.markforge.feature.latex.engine.EngineStatus
import kotlinx.coroutines.delay
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

private enum class Pane { SOURCE, PDF }

/**
 * A LaTeX project: editor with snippet bar, file tree, on-device compile, error list that jumps to
 * the line, and the compiled PDF next to the source (wide screens) or one tap away (phones).
 * [pdfPreview] is provided by the app so this module doesn't depend on the PDF feature.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LatexProjectScreen(
    projectName: String,
    onBack: () -> Unit,
    onOpenPdf: (path: String) -> Unit,
    pdfPreview: @Composable (path: String, version: Long, modifier: Modifier) -> Unit,
    viewModel: LatexProjectViewModel = koinViewModel(key = "latex:$projectName", parameters = { parametersOf(projectName) }),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val engine by viewModel.engineStatus.collectAsStateWithLifecycle()
    val progress by viewModel.engineProgress.collectAsStateWithLifecycle()
    var pane by remember { mutableStateOf(Pane.SOURCE) }
    var filesOpen by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var diagnosticsOpen by remember { mutableStateOf(false) }

    val exportPdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { it?.let(viewModel::exportPdf) }
    val exportZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { it?.let(viewModel::exportZip) }

    // System pickers live here, not in the files sheet: their results then arrive even if the sheet
    // was closed meanwhile. pickFor remembers which project folder the picker was opened for.
    var pickFor by rememberSaveable { mutableStateOf("") }
    val importImage = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importImage(it, pickFor.ifEmpty { "images" }) }
    }
    val importFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        viewModel.importFiles(uris, pickFor)
    }
    val importFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { viewModel.importFolder(it, pickFor) }
    }
    val importZip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importZip(it, pickFor) }
    }
    val pickers = remember {
        Pickers(
            image = { folder -> pickFor = folder; importImage.launch(arrayOf("image/png", "image/jpeg", "image/webp", "application/pdf")) },
            files = { folder -> pickFor = folder; importFiles.launch(arrayOf("*/*")) },
            folder = { folder -> pickFor = folder; importFolder.launch(null) },
            zip = { folder -> pickFor = folder; importZip.launch(dev.markforge.feature.latex.project.ZipSupport.ZIP_TYPES) },
        )
    }

    LaunchedEffect(state.message) {
        if (state.message != null) {
            delay(4000)
            viewModel.messageShown()
        }
    }
    // Show the PDF after a successful compile; show the errors after a failed one.
    LaunchedEffect(state.result) {
        val r = state.result ?: return@LaunchedEffect
        when {
            r.success -> pane = Pane.PDF
            !r.stopped -> diagnosticsOpen = true
        }
    }

    // Android freezes apps soon after the screen goes off: keep it on while a compile or download runs.
    val screen = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(state.compiling) {
        screen.keepScreenOn = state.compiling
        onDispose { screen.keepScreenOn = false }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TexEngineHost(viewModel.engine)
        BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
            val wide = maxWidth >= 840.dp
            Column(Modifier.fillMaxSize()) {
                // Over a solid editor background there is nothing to refract: frosted glass.
                androidx.compose.runtime.CompositionLocalProvider(dev.markforge.core.designsystem.glass.LocalGlassBackdrop provides null) {
                    dev.markforge.core.designsystem.component.LiquidGlassTopBar(
                        title = projectName,
                        subtitle = (state.openFile ?: "No file open") + if (state.dirty) " (editing)" else "",
                        onBack = onBack,
                    ) {
                        dev.markforge.core.designsystem.component.GlassToolbarIcon(MarkForgeIcons.FolderOpen, "Project files", { filesOpen = true })
                        CompileButton(engine, state.compiling, onCompile = viewModel::compile, onStop = viewModel::stopCompile)
                        Box {
                            dev.markforge.core.designsystem.component.GlassToolbarIcon(MarkForgeIcons.More, "More options", { menu = true })
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text("Open PDF in reader") }, enabled = state.pdfPath != null, onClick = {
                                    menu = false
                                    state.pdfPath?.let(onOpenPdf)
                                })
                                DropdownMenuItem(text = { Text("Export PDF") }, enabled = state.pdfPath != null, onClick = {
                                    menu = false
                                    exportPdf.launch(projectName + ".pdf")
                                })
                                DropdownMenuItem(text = { Text("Export project as .zip") }, onClick = {
                                    menu = false
                                    exportZip.launch("$projectName.zip")
                                })
                                DropdownMenuItem(text = { Text("Show compile log") }, enabled = state.result != null, onClick = {
                                    menu = false
                                    diagnosticsOpen = true
                                })
                                DropdownMenuItem(text = { Text("Remove build files") }, onClick = {
                                    menu = false
                                    viewModel.cleanBuildFiles()
                                })
                            }
                        }
                    }
                }

                if (!wide) {
                    SegmentedChoice(
                        options = Pane.entries,
                        selected = pane,
                        label = { if (it == Pane.SOURCE) "Source" else "PDF" },
                        onSelect = { pane = it },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                EngineBanner(engine, state.fetching ?: progress, state.compiling, state.compileStartedAt, onRestart = viewModel::restartEngine)

                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (wide) {
                        Row(Modifier.fillMaxSize()) {
                            SourcePane(state, viewModel, Modifier.weight(1f).fillMaxHeight())
                            Box(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
                            PdfPane(state, pdfPreview, Modifier.weight(1f).fillMaxHeight())
                        }
                    } else if (pane == Pane.SOURCE) {
                        SourcePane(state, viewModel, Modifier.fillMaxSize())
                    } else {
                        PdfPane(state, pdfPreview, Modifier.fillMaxSize())
                    }
                }
                DiagnosticsBar(state, onOpen = { diagnosticsOpen = true })
            }
        }
        state.message?.let { msg ->
            LiquidGlassCard(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 72.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            ) { Text(msg, style = MaterialTheme.typography.bodyMedium) }
        }
        state.error?.let { err ->
            LiquidGlassCard(Modifier.align(Alignment.Center).padding(24.dp)) {
                Text(err, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(12.dp))
                GlassPillButton("Go back", onBack)
            }
        }
    }

    if (filesOpen) {
        ModalBottomSheet(onDismissRequest = { filesOpen = false }) {
            FilesSheet(state, viewModel, pickers, onOpened = { filesOpen = false; pane = Pane.SOURCE })
        }
    }
    if (diagnosticsOpen && state.result != null) {
        ModalBottomSheet(onDismissRequest = { diagnosticsOpen = false }) {
            DiagnosticsSheet(state, onJump = {
                diagnosticsOpen = false
                pane = Pane.SOURCE
                viewModel.jumpTo(it)
            })
        }
    }
}

/** Pickers for adding files to a project folder ("" = the project root). */
private class Pickers(
    val image: (String) -> Unit,
    val files: (String) -> Unit,
    val folder: (String) -> Unit,
    val zip: (String) -> Unit,
)

@Composable
private fun CompileButton(engine: EngineStatus, compiling: Boolean, onCompile: () -> Unit, onStop: () -> Unit) {
    if (compiling) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            TextButton(onClick = onStop) { Text("Stop", fontWeight = FontWeight.SemiBold, color = Color(0xFFD9534F)) }
        }
    } else {
        // After a failure, Compile starts a fresh engine and compiles.
        TextButton(onClick = onCompile, enabled = engine is EngineStatus.Ready || engine is EngineStatus.Failed) {
            Text("Compile", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun EngineBanner(engine: EngineStatus, progress: String?, compiling: Boolean, startedAt: Long?, onRestart: () -> Unit) {
    // Ticks once a second while compiling, so long compiles show they are still going.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    if (compiling && startedAt != null) {
        LaunchedEffect(startedAt) {
            while (true) {
                now = System.currentTimeMillis()
                delay(1000)
            }
        }
    }
    val text = when {
        compiling -> (progress ?: "Compiling") + (startedAt?.let { " \u00b7 " + formatElapsed(now - it) } ?: "") +
            ". No time limit: large documents take as long as they need."
        engine is EngineStatus.Loading -> progress?.takeIf { it.startsWith("Restarting") }
            ?: "Starting the TeX engine. The first start loads TeX Live into memory and can take a while."
        engine is EngineStatus.Failed -> engine.message
        else -> null
    } ?: return
    Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = if (engine is EngineStatus.Failed && !compiling) Color(0xFFD9534F) else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (engine is EngineStatus.Failed && !compiling) TextButton(onClick = onRestart) { Text("Restart engine") }
    }
}

private fun formatElapsed(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

@Composable
private fun SourcePane(state: ProjectUiState, viewModel: LatexProjectViewModel, modifier: Modifier) {
    Column(modifier) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(Snippets.all, key = { it.label }) { s ->
                LiquidGlassSurface(shape = CircleShape, onClick = { viewModel.applySnippet(s) }, onClickLabel = "Insert ${s.label}") {
                    Text(
                        s.label,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MarkForgeFonts.Mono),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }
        if (state.openFile == null) {
            Text(
                "Open a file from the folder button.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(24.dp),
            )
        } else {
            CodeEditor(
                value = state.editor,
                onValueChange = viewModel::onEdit,
                jumpLine = state.jumpLine,
                onJumpHandled = viewModel::jumpHandled,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun PdfPane(state: ProjectUiState, pdfPreview: @Composable (String, Long, Modifier) -> Unit, modifier: Modifier) {
    val path = state.pdfPath
    if (path == null) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text(
                "Compile to see the PDF here.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    } else {
        pdfPreview(path, state.pdfVersion, modifier)
    }
}

@Composable
private fun DiagnosticsBar(state: ProjectUiState, onOpen: () -> Unit) {
    val r = state.result ?: return
    val errors = r.diagnostics.count { it.severity == Severity.ERROR }
    val warnings = r.diagnostics.size - errors
    val summary = when {
        r.success && r.diagnostics.isEmpty() -> "PDF ready in %.1f s".format(r.durationMs / 1000.0)
        r.success && errors > 0 -> "PDF ready, $errors ${if (errors == 1) "error" else "errors"} in the document"
        r.success -> "PDF ready, $warnings ${if (warnings == 1) "warning" else "warnings"}"
        else -> "$errors ${if (errors == 1) "error" else "errors"}. Tap to see where."
    }
    LiquidGlassSurface(
        modifier = Modifier.navigationBarsPadding().padding(horizontal = 10.dp, vertical = 6.dp).fillMaxWidth().height(48.dp),
        shape = RoundedCornerShape(24.dp),
        onClick = onOpen,
        onClickLabel = "Show compile messages",
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(if (!r.success) Color(0xFFD9534F) else if (errors > 0) Color(0xFFD9822B) else Color(0xFF2DA44E)))
            Spacer(Modifier.width(10.dp))
            Text(summary, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun DiagnosticsSheet(state: ProjectUiState, onJump: (CompileError) -> Unit) {
    val r = state.result ?: return
    var showLog by remember { mutableStateOf(r.diagnostics.isEmpty() && !r.success) }
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (!r.success) "Compile failed" else if (r.errors.isNotEmpty()) "Compiled with errors" else "Compiled", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = { showLog = !showLog }) { Text(if (showLog) "Messages" else "Full log") }
        }
        Text(
            "%d %s, %.1f s".format(r.passes, if (r.passes == 1) "pass" else "passes", r.durationMs / 1000.0),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        if (showLog) {
            val tail = r.log.takeLast(20_000)
            LazyColumn(Modifier.heightIn(max = 480.dp).padding(horizontal = 16.dp, vertical = 8.dp)) {
                item { Text(tail, style = MaterialTheme.typography.bodySmall.copy(fontFamily = MarkForgeFonts.Mono)) }
            }
        } else {
            if (r.diagnostics.isEmpty()) {
                Text("No errors or warnings.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(24.dp))
            }
            LazyColumn(Modifier.heightIn(max = 480.dp)) {
                items(r.diagnostics) { d -> DiagnosticRow(d, state.project?.mainFile, onJump) }
            }
        }
    }
}

@Composable
private fun DiagnosticRow(d: CompileError, mainFile: String?, onJump: (CompileError) -> Unit) {
    val color = when (d.severity) {
        Severity.ERROR -> Color(0xFFD9534F)
        Severity.WARNING -> Color(0xFFD9822B)
        Severity.BADBOX -> Color(0xFF8C8C8C)
    }
    Row(
        Modifier.fillMaxWidth().clickable(enabled = d.line != null, onClickLabel = "Go to line ${d.line}") { onJump(d) }
            .padding(horizontal = 24.dp, vertical = 10.dp),
    ) {
        Box(Modifier.padding(top = 6.dp).size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(12.dp))
        Column {
            if (d.line != null) {
                Text(
                    "${d.file ?: mainFile ?: ""}:${d.line}",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MarkForgeFonts.Mono),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(d.message, style = MaterialTheme.typography.bodyMedium, fontWeight = if (d.severity == Severity.ERROR) FontWeight.SemiBold else FontWeight.Normal)
            d.hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** Where new and imported files go: "" is the project root, otherwise a folder path like "sections". */
private fun folderLabel(folder: String) = if (folder.isEmpty()) "project root" else "$folder/"

@Composable
private fun FilesSheet(state: ProjectUiState, viewModel: LatexProjectViewModel, pickers: Pickers, onOpened: () -> Unit) {
    // The folder new files, new folders and imports go into. Tap a folder to choose it.
    var target by rememberSaveable { mutableStateOf("") }
    // Folders whose contents are hidden (all folders start open).
    var collapsed by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var newFileIn by remember { mutableStateOf<String?>(null) }
    var newFolderIn by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<LatexFile?>(null) }
    var deleting by remember { mutableStateOf<LatexFile?>(null) }
    val folders = remember(state.files) { state.files.filter { it.isDirectory }.map { it.relativePath }.toSet() }
    if (target.isNotEmpty() && target !in folders) target = ""
    val visible = remember(state.files, collapsed) {
        state.files.filter { f -> collapsed.none { c -> f.relativePath.startsWith("$c/") } }
    }

    fun newFile(folder: String) { newFileIn = folder }
    fun newFolder(folder: String) { newFolderIn = folder }

    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Text("Files", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
        Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Adding to: ${folderLabel(target)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            if (target.isNotEmpty()) TextButton(onClick = { target = "" }) { Text("Use root") }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { GlassPillButton("New file", { newFile(target) }, icon = MarkForgeIcons.Add) }
            item { GlassPillButton("New folder", { newFolder(target) }, icon = MarkForgeIcons.FolderOpen) }
            item { GlassPillButton("Upload files", { pickers.files(target) }) }
            item { GlassPillButton("Upload folder", { pickers.folder(target) }) }
            item { GlassPillButton("Upload .zip", { pickers.zip(target) }) }
            item { GlassPillButton("Add image", { pickers.image(target) }) }
        }
        state.busy?.let {
            Row(Modifier.padding(horizontal = 24.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
        }
        LazyColumn(Modifier.heightIn(max = 520.dp)) {
            items(visible, key = { it.relativePath }) { f ->
                FileRow(
                    file = f,
                    isMain = f.relativePath == state.project?.mainFile,
                    isOpen = f.relativePath == state.openFile,
                    isTarget = f.isDirectory && f.relativePath == target,
                    isCollapsed = f.isDirectory && f.relativePath in collapsed,
                    onToggle = {
                        collapsed = if (f.relativePath in collapsed) collapsed - f.relativePath else collapsed + f.relativePath
                    },
                    onClick = {
                        when {
                            f.isDirectory -> {
                                target = if (target == f.relativePath) "" else f.relativePath
                                collapsed = collapsed - f.relativePath
                            }
                            f.kind == LatexFileKind.IMAGE || f.kind == LatexFileKind.PDF -> viewModel.insertGraphics(f.relativePath).also { onOpened() }
                            else -> viewModel.open(f.relativePath).also { onOpened() }
                        }
                    },
                    onSetMain = { viewModel.setMain(f.relativePath) },
                    onRename = { renaming = f },
                    onDelete = { deleting = f },
                    onNewFileHere = { newFile(f.relativePath) },
                    onNewFolderHere = { newFolder(f.relativePath) },
                    onImportFilesHere = { pickers.files(f.relativePath) },
                    onImportFolderHere = { pickers.folder(f.relativePath) },
                    onImportZipHere = { pickers.zip(f.relativePath) },
                    onAddImageHere = { pickers.image(f.relativePath) },
                )
            }
        }
        Text(
            "Tap a folder to add new and uploaded files to it (or use its \u22ee menu); tap the arrow to fold it. " +
                "Tap an image to insert \\includegraphics for it. WebP images are converted to PNG, because pdfTeX can't read WebP.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
    }

    newFileIn?.let { folder ->
        NameDialog("New file in ${folderLabel(folder)}", "chapter.tex", "Name (.tex is added if you leave it out)", "Create", onDismiss = { newFileIn = null }) {
            newFileIn = null
            viewModel.createFile(folder, it)
            onOpened()
        }
    }
    newFolderIn?.let { folder ->
        NameDialog("New folder in ${folderLabel(folder)}", "sections", "Folder name", "Create", onDismiss = { newFolderIn = null }) {
            newFolderIn = null
            viewModel.createFolder(folder, it)
            target = if (folder.isEmpty()) it.trim('/') else "$folder/${it.trim('/')}"
        }
    }
    renaming?.let { f ->
        NameDialog("Rename", f.relativePath.substringAfterLast('/'), "New name", "Rename", onDismiss = { renaming = null }) {
            renaming = null
            viewModel.rename(f.relativePath, it)
        }
    }
    deleting?.let { f ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${f.relativePath.substringAfterLast('/')}?") },
            text = { Text(if (f.isDirectory) "The folder and everything in it will be deleted." else "This file will be deleted.") },
            confirmButton = { TextButton(onClick = { viewModel.delete(f.relativePath); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun FileRow(
    file: LatexFile,
    isMain: Boolean,
    isOpen: Boolean,
    isTarget: Boolean,
    isCollapsed: Boolean,
    onToggle: () -> Unit,
    onClick: () -> Unit,
    onSetMain: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onNewFileHere: () -> Unit,
    onNewFolderHere: () -> Unit,
    onImportFilesHere: () -> Unit,
    onImportFolderHere: () -> Unit,
    onImportZipHere: () -> Unit,
    onAddImageHere: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val depth = file.relativePath.count { it == '/' }
    val name = file.relativePath.substringAfterLast('/')
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (isTarget) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClickLabel = if (file.isDirectory) "Add files to $name" else "Open $name", onClick = onClick)
            .padding(start = (8 + depth * 16).dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (file.isDirectory) {
            Text(
                if (isCollapsed) "\u25B8" else "\u25BE",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clickable(onClickLabel = if (isCollapsed) "Show $name" else "Fold $name", onClick = onToggle)
                    .padding(horizontal = 4.dp),
            )
        } else {
            Spacer(Modifier.width(18.dp))
        }
        Spacer(Modifier.width(2.dp))
        Icon(
            if (file.isDirectory) MarkForgeIcons.FolderOpen else MarkForgeIcons.Document,
            null,
            Modifier.size(18.dp),
            tint = if (isTarget) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            name + (if (file.isDirectory) "/" else "") + (if (isMain) "  (main)" else ""),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (isOpen || isTarget) FontWeight.SemiBold else FontWeight.Normal,
            color = if (isOpen || isTarget) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Box {
            IconButton(onClick = { menu = true }) { Icon(MarkForgeIcons.More, contentDescription = "Options for ${file.relativePath}") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (file.isDirectory) {
                    DropdownMenuItem(text = { Text("New file here") }, onClick = { menu = false; onNewFileHere() })
                    DropdownMenuItem(text = { Text("New folder here") }, onClick = { menu = false; onNewFolderHere() })
                    DropdownMenuItem(text = { Text("Upload files here") }, onClick = { menu = false; onImportFilesHere() })
                    DropdownMenuItem(text = { Text("Upload folder here") }, onClick = { menu = false; onImportFolderHere() })
                    DropdownMenuItem(text = { Text("Upload .zip here") }, onClick = { menu = false; onImportZipHere() })
                    DropdownMenuItem(text = { Text("Add image here") }, onClick = { menu = false; onAddImageHere() })
                }
                if (file.kind == LatexFileKind.TEX && !isMain) {
                    DropdownMenuItem(text = { Text("Set as main file") }, onClick = { menu = false; onSetMain() })
                }
                DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onRename() })
                DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete() })
            }
        }
    }
}
