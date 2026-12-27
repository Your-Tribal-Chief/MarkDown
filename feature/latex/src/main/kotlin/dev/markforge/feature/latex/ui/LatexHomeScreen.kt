package dev.markforge.feature.latex.ui

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.markforge.core.designsystem.component.GlassPillButton
import dev.markforge.core.designsystem.component.LargeTitle
import dev.markforge.core.designsystem.component.LiquidGlassCard
import dev.markforge.core.designsystem.icon.MarkForgeIcons
import dev.markforge.core.model.LatexProject
import dev.markforge.feature.latex.project.LatexTemplate
import dev.markforge.feature.latex.project.ZipSupport
import kotlinx.coroutines.delay
import org.koin.androidx.compose.koinViewModel

@Composable
fun LatexHomeScreen(
    contentPadding: PaddingValues,
    onOpenProject: (String) -> Unit,
    viewModel: LatexHomeViewModel = koinViewModel(),
) {
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<LatexProject?>(null) }
    var deleting by remember { mutableStateOf<LatexProject?>(null) }
    var exporting by remember { mutableStateOf<LatexProject?>(null) }
    val importing by viewModel.importing.collectAsStateWithLifecycle()
    val packagesInfo by viewModel.packagesInfo.collectAsStateWithLifecycle()
    var clearingPackages by remember { mutableStateOf(false) }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.importFolder(uri, onOpenProject)
    }
    val pickZip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importZip(uri, onOpenProject)
    }
    val exportZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val p = exporting
        if (uri != null && p != null) viewModel.exportZip(p, uri)
        exporting = null
    }

    LaunchedEffect(Unit) { viewModel.refresh() }
    LaunchedEffect(message) {
        if (message != null) {
            delay(3500)
            viewModel.messageShown()
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(top = 12.dp, bottom = contentPadding.calculateBottomPadding()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            LargeTitle("LaTeX", subtitle = "Write and compile to PDF on this phone. No internet or server needed.")
            Spacer(Modifier.height(16.dp))
            // Wraps on narrow phones: in a scrolling row, Import .zip was off screen with nothing to show it.
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            androidx.compose.foundation.layout.FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlassPillButton("New project", { creating = true }, icon = MarkForgeIcons.Add, prominent = true)
                GlassPillButton("Import folder", { pickFolder.launch(null) }, icon = MarkForgeIcons.FolderOpen, enabled = !importing)
                GlassPillButton("Import .zip", { pickZip.launch(ZipSupport.ZIP_TYPES) }, icon = MarkForgeIcons.FolderOpen, enabled = !importing)
            }
            if (importing) {
                Text(
                    "Importing into MarkForge…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp),
                )
            }
            message?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp))
            }
            PackagesRow(packagesInfo, onToggle = viewModel::setAutoDownload, onClear = { clearingPackages = true })
        }
        val list = projects
        if (list != null && list.isEmpty()) {
            item {
                LiquidGlassCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                    Text("No projects yet", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Start from a template (article, two-column paper, math assignment, Beamer slides or CV), or import " +
                            "a folder or a .zip that already has your .tex files, for example a project downloaded from " +
                            "Overleaf (Menu > Download > Source). " +
                            "The first compile loads TeX Live into memory and takes a little longer.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        items(list.orEmpty(), key = { it.name }) { p ->
            var menu by remember { mutableStateOf(false) }
            LiquidGlassCard(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                onClick = { onOpenProject(p.name) },
                contentPadding = PaddingValues(start = 18.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${p.mainFile}, edited ${DateUtils.getRelativeTimeSpanString(p.createdEpochMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(MarkForgeIcons.More, contentDescription = "Options for ${p.name}") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renaming = p })
                            DropdownMenuItem(text = { Text("Export as .zip") }, onClick = {
                                menu = false
                                exporting = p
                                exportZip.launch("${p.name}.zip")
                            })
                            DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; deleting = p })
                        }
                    }
                }
            }
        }
    }

    if (creating) {
        NewProjectDialog(
            onDismiss = { creating = false },
            onCreate = { name, template ->
                creating = false
                viewModel.create(name, template, onOpenProject)
            },
        )
    }
    renaming?.let { p ->
        NameDialog("Rename project", p.name, "Project name", "Rename", onDismiss = { renaming = null }) {
            viewModel.rename(p, it)
            renaming = null
        }
    }
    if (clearingPackages) {
        AlertDialog(
            onDismissRequest = { clearingPackages = false },
            title = { Text("Remove downloaded packages?") },
            text = { Text("${packagesInfo.names.size} TeX packages downloaded from TeX Live are removed. They are downloaded again when a document needs them.") },
            confirmButton = { TextButton(onClick = { viewModel.clearPackages(); clearingPackages = false }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { clearingPackages = false }) { Text("Cancel") } },
        )
    }
    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${p.name}?") },
            text = { Text("The project folder and every file in it are removed from this phone.") },
            confirmButton = { TextButton(onClick = { viewModel.delete(p); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

/** Missing-package downloads: on/off, and what has been downloaded so far. */
@Composable
private fun PackagesRow(info: LatexHomeViewModel.PackagesInfo, onToggle: (Boolean) -> Unit, onClear: () -> Unit) {
    Column(Modifier.padding(horizontal = 22.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Download missing packages", style = MaterialTheme.typography.titleSmall)
                Text(
                    "When a document needs a class or package that isn't built in (acmart, IEEEtran, …), " +
                        "it is downloaded from TeX Live once and then works offline.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = info.autoDownload, onCheckedChange = onToggle)
        }
        if (info.names.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Downloaded: ${info.names.joinToString()} (%.1f MB)".format(info.bytes / 1e6),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(onClick = onClear) { Text("Remove") }
            }
        }
    }
}

@Composable
private fun NewProjectDialog(onDismiss: () -> Unit, onCreate: (String, LatexTemplate) -> Unit) {
    var name by remember { mutableStateOf("") }
    var template by remember { mutableStateOf(LatexTemplate.ARTICLE) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New LaTeX project") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(value = name, onValueChange = { name = it.take(60) }, label = { Text("Project name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                LatexTemplate.entries.forEach { t ->
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.RadioButton) { template = t }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = template == t, onClick = { template = t })
                        Column {
                            Text(t.title, style = MaterialTheme.typography.titleSmall)
                            Text(t.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name.ifBlank { template.title }, template) }) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun NameDialog(title: String, initial: String, label: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value = text, onValueChange = { text = it.take(80) }, label = { Text(label) }, singleLine = true) },
        confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { onConfirm(text.trim()) }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
