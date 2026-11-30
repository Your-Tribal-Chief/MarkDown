package dev.markforge.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.markforge.app.ui.ScreenChrome
import dev.markforge.core.data.latex.LatexProjectRepository
import dev.markforge.core.data.latex.LatexTemplate
import dev.markforge.core.designsystem.glass.LiquidGlassCard
import dev.markforge.core.designsystem.glass.LiquidPillButton
import dev.markforge.core.model.LatexProject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

class LatexHomeViewModel(private val repo: LatexProjectRepository) : ViewModel() {
    private val _projects = MutableStateFlow<List<Pair<LatexProject, Int>>>(emptyList())
    val projects: StateFlow<List<Pair<LatexProject, Int>>> = _projects.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    init { refresh() }

    fun refresh() = viewModelScope.launch(Dispatchers.IO) {
        _projects.value = repo.list().map { it to repo.files(it.name).count { f -> !f.relativePath.endsWith("/") } }
    }

    fun create(name: String, template: LatexTemplate) = viewModelScope.launch(Dispatchers.IO) {
        runCatching { repo.create(name, template) }.onFailure { _error.value = it.message }
        refresh()
    }

    fun delete(name: String) = viewModelScope.launch(Dispatchers.IO) {
        repo.delete(name)
        refresh()
    }

    fun dismissError() { _error.value = null }
}

@Composable
fun LatexHomeScreen(vm: LatexHomeViewModel = koinViewModel()) {
    val projects by vm.projects.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }
    ScreenChrome(title = "LaTeX", subtitle = "Projects stored on this device")

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = ScreenPadding,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            LiquidPillButton("New project", icon = Icons.Filled.Add, prominent = true, onClick = { creating = true })
        }
        item {
            ComingNextCard(
                "Editor and compiler arrive in Phase 4",
                "Projects you create now already live in app storage. Phase 4 adds the code editor " +
                    "and on-device pdfTeX compilation, with no internet needed.",
            )
        }
        items(projects, key = { it.first.name }) { (p, count) ->
            LiquidGlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            "${p.mainFile}  $count items",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { vm.delete(p.name) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete ${p.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    if (creating) {
        NewProjectDialog(
            onCreate = { name, t -> vm.create(name, t); creating = false },
            onDismiss = { creating = false },
        )
    }
    error?.let { msg ->
        AlertDialog(
            onDismissRequest = vm::dismissError,
            confirmButton = { TextButton(onClick = vm::dismissError) { Text("OK") } },
            title = { Text("Couldn't create project") },
            text = { Text(msg) },
        )
    }
}

@Composable
private fun NewProjectDialog(onCreate: (String, LatexTemplate) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var template by remember { mutableStateOf(LatexTemplate.BLANK_ARTICLE) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New LaTeX project") },
        text = {
            Column {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Project name") }, singleLine = true)
                LatexTemplate.entries.forEach { t ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected = t == template, role = Role.RadioButton, onClick = { template = t }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = t == template, onClick = null)
                        Text(t.title, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onCreate(name, template) }) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
