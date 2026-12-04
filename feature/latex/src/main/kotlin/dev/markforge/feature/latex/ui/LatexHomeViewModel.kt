package dev.markforge.feature.latex.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.markforge.core.model.LatexProject
import dev.markforge.feature.latex.engine.TexEngine
import dev.markforge.feature.latex.engine.TexPackages
import dev.markforge.feature.latex.project.DocumentTreeNode
import dev.markforge.feature.latex.project.LatexProjectStore
import dev.markforge.feature.latex.project.LatexTemplate
import dev.markforge.feature.latex.project.ZipImporter
import dev.markforge.feature.latex.project.ZipSupport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LatexHomeViewModel(
    private val store: LatexProjectStore,
    private val appContext: Context,
    private val packages: TexPackages,
    private val engine: TexEngine,
) : ViewModel() {
    private val _projects = MutableStateFlow<List<LatexProject>?>(null)
    val projects: StateFlow<List<LatexProject>?> = _projects.asStateFlow()
    private val _importing = MutableStateFlow(false)
    val importing: StateFlow<Boolean> = _importing.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /** Packages downloaded from TeX Live, their total size, and whether downloading is on. */
    data class PackagesInfo(val names: List<String>, val bytes: Long, val autoDownload: Boolean)

    private val _packagesInfo = MutableStateFlow(PackagesInfo(emptyList(), 0L, true))
    val packagesInfo: StateFlow<PackagesInfo> = _packagesInfo.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            _projects.value = withContext(Dispatchers.IO) { store.list() }
            _packagesInfo.value = withContext(Dispatchers.IO) {
                PackagesInfo(packages.installed(), packages.sizeBytes(), LatexSettings.autoDownload(appContext))
            }
        }
    }

    fun setAutoDownload(on: Boolean) {
        LatexSettings.setAutoDownload(appContext, on)
        _packagesInfo.value = _packagesInfo.value.copy(autoDownload = on)
    }

    /** Deletes every downloaded package; the TeX engine restarts without them. */
    fun clearPackages() = io {
        packages.clear()
        engine.restart()
        _message.value = "Removed the downloaded TeX packages."
    }

    fun create(name: String, template: LatexTemplate, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val files = template.assetPaths().associate { (rel, asset) -> rel to appContext.assets.open(asset).use { it.readBytes() } }
                    store.create(name, files)
                }
            }.onSuccess {
                refresh()
                onCreated(it.name)
            }.onFailure { _message.value = it.message ?: "Couldn't create the project." }
        }
    }

    /** Imports a picked folder as a new project and opens it. */
    fun importFolder(treeUri: Uri, onImported: (String) -> Unit) {
        viewModelScope.launch {
            _importing.value = true
            runCatching {
                withContext(Dispatchers.IO) {
                    val source = DocumentTreeNode.fromTree(appContext, treeUri)
                    store.importProject(source.name, source)
                }
            }.onSuccess { (project, stats) ->
                refresh()
                _message.value = "Imported ${project.name}: ${stats.summary()}. Main file: ${project.mainFile}"
                onImported(project.name)
            }.onFailure { _message.value = "Couldn't import the folder: ${it.message ?: "storage error"}" }
            _importing.value = false
        }
    }

    /** Imports a picked .zip (e.g. Overleaf's "Download Source") as a new project and opens it. */
    fun importZip(uri: Uri, onImported: (String) -> Unit) {
        viewModelScope.launch {
            _importing.value = true
            runCatching {
                withContext(Dispatchers.IO) {
                    ZipSupport.useOwnPathChecks()
                    val name = ZipImporter.projectNameFor(ZipSupport.displayName(appContext, uri) ?: "Imported project.zip")
                    store.importZipProject(name, ZipSupport.opener(appContext, uri))
                }
            }.onSuccess { (project, stats) ->
                refresh()
                _message.value = "Imported ${project.name}: ${stats.summary()}. Main file: ${project.mainFile}" +
                    if (stats.skipped.isNotEmpty()) ". Skipped: " + stats.skipped.take(3).joinToString() else ""
                onImported(project.name)
            }.onFailure { _message.value = "Couldn't import the .zip: ${it.message ?: "storage error"}" }
            _importing.value = false
        }
    }

    fun rename(project: LatexProject, name: String) = io { store.rename(project, name) }

    fun delete(project: LatexProject) = io { store.delete(project) }

    fun exportZip(project: LatexProject, target: Uri) = io {
        appContext.contentResolver.openOutputStream(target)?.use { store.exportZip(project, it) }
        _message.value = "Exported ${project.name}.zip"
    }

    fun messageShown() {
        _message.value = null
    }

    private fun io(block: suspend () -> Unit) {
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { block() } }.onFailure { _message.value = it.message }
            refresh()
        }
    }
}
