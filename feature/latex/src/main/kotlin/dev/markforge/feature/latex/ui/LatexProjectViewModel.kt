package dev.markforge.feature.latex.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.markforge.core.model.CompileError
import dev.markforge.core.model.CompileResult
import dev.markforge.core.model.LatexFile
import dev.markforge.core.model.LatexFileKind
import dev.markforge.core.model.LatexProject
import dev.markforge.feature.latex.editor.EditState
import dev.markforge.feature.latex.editor.EditorAssist
import dev.markforge.feature.latex.editor.Snippet
import dev.markforge.feature.latex.editor.Snippets
import dev.markforge.feature.latex.engine.EngineStatus
import dev.markforge.feature.latex.engine.TexEngine
import dev.markforge.feature.latex.project.CompileManifest
import dev.markforge.feature.latex.project.GraphicsPath
import dev.markforge.feature.latex.project.LatexProjectStore
import dev.markforge.feature.latex.project.ZipSupport
import dev.markforge.feature.latex.engine.TexPackages
import dev.markforge.core.model.Severity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

data class ProjectUiState(
    val project: LatexProject? = null,
    val files: List<LatexFile> = emptyList(),
    val openFile: String? = null,
    val editor: TextFieldValue = TextFieldValue(""),
    val dirty: Boolean = false,
    val compiling: Boolean = false,
    val result: CompileResult? = null,
    val pdfPath: String? = null,
    /** Bumped after every successful compile so the preview reloads. */
    val pdfVersion: Long = 0L,
    val message: String? = null,
    /** 1-based line the editor should scroll to (consumed by the UI). */
    val jumpLine: Int? = null,
    val error: String? = null,
    /** A long file operation in progress (e.g. importing a folder). */
    val busy: String? = null,
    /** When the compile in progress started (for the elapsed-time display). */
    val compileStartedAt: Long? = null,
    /** What the package downloader is doing during a compile ("Downloading acmart…"). */
    val fetching: String? = null,
)

class LatexProjectViewModel(
    private val projectName: String,
    private val store: LatexProjectStore,
    val engine: TexEngine,
    private val appContext: Context,
) : ViewModel() {
    private val _state = MutableStateFlow(ProjectUiState())
    val state: StateFlow<ProjectUiState> = _state.asStateFlow()
    val engineStatus: StateFlow<EngineStatus> = engine.status
    val engineProgress: StateFlow<String?> = engine.progress
    private var autosave: Job? = null
    /** Packages the last compile downloaded (named in the "Compiled" message). */
    private var lastFetched: List<String> = emptyList()

    init {
        viewModelScope.launch {
            val project = withContext(Dispatchers.IO) { store.get(projectName) }
            if (project == null) {
                _state.update { it.copy(error = "This project no longer exists.") }
                return@launch
            }
            val pdf = store.outputPdf(project).takeIf { it.isFile }
            _state.update { it.copy(project = project, pdfPath = pdf?.absolutePath, pdfVersion = pdf?.lastModified() ?: 0L) }
            refreshTree()
            open(project.mainFile)
        }
    }

    private suspend fun refreshTree() {
        val p = _state.value.project ?: return
        val tree = withContext(Dispatchers.IO) { store.tree(p) }
        val updated = withContext(Dispatchers.IO) { store.get(p.name) } ?: p
        _state.update { it.copy(files = tree, project = updated) }
    }

    fun open(rel: String) {
        val p = _state.value.project ?: return
        val ext = rel.substringAfterLast('.', "").lowercase()
        if (ext !in LatexProjectStore.EDITABLE_EXTENSIONS) {
            say("${rel.substringAfterLast('/')} isn't a text file. Images are included with \\includegraphics.")
            return
        }
        viewModelScope.launch {
            saveNow()
            runCatching { withContext(Dispatchers.IO) { store.read(p, rel) } }
                .onSuccess { text -> _state.update { it.copy(openFile = rel, editor = TextFieldValue(text, TextRange(0)), dirty = false) } }
                .onFailure { say("Couldn't open $rel: ${it.message}") }
        }
    }

    /** Every keystroke. Typing helpers only touch single-character inserts, so IME composition survives. */
    fun onEdit(value: TextFieldValue) {
        val before = _state.value.editor
        val textChanged = value.text != before.text
        val assisted = if (textChanged && value.composition == null) {
            val b = EditState(before.text, before.selection.start, before.selection.end)
            val a = EditState(value.text, value.selection.start, value.selection.end)
            val r = EditorAssist.afterInput(b, a)
            if (r == a) value else TextFieldValue(r.text, TextRange(r.selStart, r.selEnd))
        } else {
            value
        }
        _state.update { it.copy(editor = assisted, dirty = it.dirty || textChanged) }
        if (textChanged) scheduleAutosave()
    }

    fun applySnippet(snippet: Snippet) = replaceEdit { Snippets.apply(it, snippet) }

    fun insertText(text: String) = replaceEdit { Snippets.insert(it, text) }

    private fun replaceEdit(f: (EditState) -> EditState) {
        val v = _state.value.editor
        val r = f(EditState(v.text, v.selection.start, v.selection.end))
        _state.update { it.copy(editor = TextFieldValue(r.text, TextRange(r.selStart, r.selEnd)), dirty = true) }
        scheduleAutosave()
    }

    private fun scheduleAutosave() {
        autosave?.cancel()
        autosave = viewModelScope.launch {
            delay(800)
            saveNow()
        }
    }

    suspend fun saveNow() {
        val s = _state.value
        val p = s.project ?: return
        val rel = s.openFile ?: return
        if (!s.dirty) return
        val text = s.editor.text
        runCatching { withContext(Dispatchers.IO) { store.write(p, rel, text) } }
            .onSuccess { _state.update { if (it.editor.text == text) it.copy(dirty = false) else it } }
            .onFailure { say("Couldn't save $rel: ${it.message}") }
    }

    fun compile() {
        val p = _state.value.project ?: return
        if (_state.value.compiling) return
        // After a crash (e.g. Android reclaimed memory), Compile starts a fresh engine first.
        if (engine.status.value is EngineStatus.Failed) engine.restart()
        viewModelScope.launch {
            _state.update { it.copy(compiling = true, compileStartedAt = System.currentTimeMillis()) }
            saveNow()
            val dir = File(p.rootPath)
            val result = compileFetchingPackages(p, dir)
            _state.update {
                it.copy(
                    compiling = false,
                    compileStartedAt = null,
                    fetching = null,
                    result = result,
                    pdfPath = result.pdfPath ?: it.pdfPath,
                    pdfVersion = if (result.success) System.currentTimeMillis() else it.pdfVersion,
                    message = when {
                        result.success -> "Compiled in %s (%d %s)".format(formatDuration(result.durationMs), result.passes, if (result.passes == 1) "pass" else "passes") +
                            if (lastFetched.isNotEmpty()) ". Downloaded from TeX Live and kept for offline use: ${lastFetched.joinToString()}" else ""
                        result.stopped -> "Compile stopped."
                        else -> null
                    },
                )
            }
            refreshTree()
        }
    }

    /**
     * Compiles; when TeX stops because a file is missing (a class like acmart.cls, a package, a
     * font) and that file belongs to a TeX Live package, downloads the package and compiles again,
     * until the document compiles or nothing more can be fetched. Downloaded packages stay on the
     * phone for every project.
     */
    private suspend fun compileFetchingPackages(p: LatexProject, dir: File): CompileResult = withContext(Dispatchers.IO) {
        val packages = engine.packages
        suspend fun once() = engine.compile(dir, CompileManifest.entries(store.tree(p), p.mainFile), p.mainFile)
        var result = once()
        if (!LatexSettings.autoDownload(appContext)) return@withContext result
        val tried = HashSet<String>()
        val problems = ArrayList<CompileError>()
        val fetched = ArrayList<String>()
        var rounds = 0
        while (!result.success && !result.stopped && rounds < MAX_FETCH_ROUNDS) {
            val missing = TexPackages.missingFiles(result.log).filter { it !in tried }
            if (missing.isEmpty()) break
            tried += missing
            val toInstall = LinkedHashSet<String>()
            for (file in missing) {
                _state.update { it.copy(fetching = "Looking up $file in TeX Live") }
                val pkg = try {
                    packages.packageFor(file)
                } catch (e: Exception) {
                    problems += CompileError(
                        "Couldn't look up $file: ${e.message ?: "no connection"}",
                        Severity.ERROR,
                        hint = "Missing packages are downloaded from TeX Live. Connect to the internet and compile again.",
                    )
                    break
                }
                when {
                    pkg == null -> problems += CompileError(
                        "$file isn't part of TeX Live",
                        Severity.ERROR,
                        hint = "Add $file to the project (Upload files), for example from the template you got it with.",
                    )
                    pkg !in packages.installed() -> toInstall += pkg
                }
            }
            if (toInstall.isEmpty()) break
            for (pkg in toInstall) {
                _state.update { it.copy(fetching = "Downloading the $pkg package") }
                try {
                    packages.install(pkg)
                    fetched += pkg
                } catch (e: Exception) {
                    problems += CompileError(
                        "Couldn't download the $pkg package: ${e.message ?: "no connection"}",
                        Severity.ERROR,
                        hint = "Connect to the internet and compile again; packages are downloaded once and then work offline.",
                    )
                }
            }
            if (fetched.isEmpty()) break
            rounds++
            _state.update { it.copy(fetching = "Compiling again with ${fetched.joinToString()}") }
            result = once()
        }
        _state.update { it.copy(fetching = null) }
        lastFetched = fetched.toList()
        if (problems.isEmpty()) result else result.copy(diagnostics = problems + result.diagnostics)
    }

    /** Opens the file an error points at and scrolls to its line. */
    fun jumpTo(error: CompileError) {
        val s = _state.value
        val target = error.file?.takeIf { f -> s.files.any { it.relativePath == f } } ?: s.project?.mainFile ?: return
        val line = error.line ?: return
        viewModelScope.launch {
            if (target != s.openFile) {
                saveNow()
                val p = s.project ?: return@launch
                val text = withContext(Dispatchers.IO) { runCatching { store.read(p, target) }.getOrNull() } ?: return@launch
                _state.update { it.copy(openFile = target, editor = TextFieldValue(text), dirty = false) }
            }
            val text = _state.value.editor.text
            val offset = EditorAssist.offsetOfLine(text, line)
            _state.update { it.copy(editor = it.editor.copy(selection = TextRange(offset)), jumpLine = line) }
        }
    }

    fun jumpHandled() = _state.update { it.copy(jumpLine = null) }

    /** Stops the compile in progress right away. */
    fun stopCompile() {
        if (_state.value.compiling) engine.cancel()
    }

    /** Starts a fresh TeX engine (after it failed to start or was stopped by Android). */
    fun restartEngine() = engine.restart()

    /* ------------------------- files ------------------------- */

    /** Creates [name] inside [folder] ("" = project root). [name] may itself contain sub-folders. */
    fun createFile(folder: String, name: String) = fileOp { p ->
        val rel = joinPath(folder, name)
        val created = store.createFile(p, rel, if (rel.endsWith(".tex")) "% ${rel.substringAfterLast('/')}\n" else "")
        refreshTree()
        open(created)
    }

    fun createFolder(folder: String, name: String) = fileOp { p ->
        store.createFolder(p, joinPath(folder, name))
        refreshTree()
    }

    fun rename(rel: String, newName: String) = fileOp { p ->
        val wasOpen = _state.value.openFile == rel
        if (wasOpen) saveNow()
        val moved = store.renameFile(p, rel, newName)
        refreshTree()
        if (wasOpen) _state.update { it.copy(openFile = moved) }
    }

    fun delete(rel: String) = fileOp { p ->
        if (rel == p.mainFile) {
            say("That's the main file. Pick another main file before deleting it.")
            return@fileOp
        }
        store.deleteFile(p, rel)
        if (_state.value.openFile == rel) _state.update { it.copy(openFile = null, editor = TextFieldValue(""), dirty = false) }
        refreshTree()
    }

    fun setMain(rel: String) = fileOp { p ->
        store.setMainFile(p, rel)
        refreshTree()
        say("${rel.substringAfterLast('/')} is now the main file.")
    }

    fun cleanBuildFiles() = fileOp { p ->
        val n = store.cleanBuildFiles(p)
        refreshTree()
        say(if (n == 0) "No build files to remove." else "Removed $n build files.")
    }

    /** Imports an image into images/. WebP is converted to PNG because pdfTeX can't read WebP. */
    fun importImage(uri: Uri, folder: String = "images") = fileOp { p ->
        val (name, bytes) = readUri(uri) ?: return@fileOp say("Couldn't read that file.")
        var fileName = name
        var data = bytes
        if (name.substringAfterLast('.', "").lowercase() == "webp") {
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@fileOp say("Couldn't decode that WebP image.")
            data = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            fileName = name.substringBeforeLast('.') + ".png"
        }
        val rel = store.importFile(p, folder, fileName, data)
        refreshTree()
        if (_state.value.openFile?.endsWith(".tex") == true) {
            insertText(GraphicsPath.includeCommand(_state.value.openFile!!, rel))
            say("Added $rel and inserted \\includegraphics at the cursor.")
        } else {
            say("Added $rel.")
        }
    }

    /** Imports picked files (.tex/.bib/.sty/.cls/images/anything) into [folder] ("" = project root). */
    fun importFiles(uris: List<Uri>, folder: String) = fileOp { p ->
        if (uris.isEmpty()) return@fileOp
        val added = uris.mapNotNull { uri ->
            val (name, bytes) = readUri(uri) ?: return@mapNotNull null
            store.importFile(p, folder, name, bytes)
        }
        refreshTree()
        say(
            when {
                added.isEmpty() -> "Couldn't read those files."
                added.size == 1 -> "Imported ${added[0]}."
                else -> "Imported ${added.size} files into ${folder.ifEmpty { "the project" }}."
            },
        )
    }

    /** Unpacks a picked .zip into [folder] of this project. Files that already exist are kept. */
    fun importZip(uri: Uri, folder: String) = fileOp { p ->
        _state.update { it.copy(busy = "Unpacking the .zip…") }
        try {
            ZipSupport.useOwnPathChecks()
            val name = displayName(uri) ?: "archive.zip"
            val stats = store.importZipInto(p, folder, ZipSupport.opener(appContext, uri))
            refreshTree()
            say("Unpacked $name into ${folder.ifEmpty { "the project" }}: ${stats.summary()}." + if (stats.skipped.isNotEmpty()) " Skipped: " + stats.skipped.take(3).joinToString() else "")
        } finally {
            _state.update { it.copy(busy = null) }
        }
    }

    /** Copies a picked folder (and everything in it) into [folder] of this project. */
    fun importFolder(treeUri: Uri, folder: String) = fileOp { p ->
        _state.update { it.copy(busy = "Copying the folder…") }
        try {
            val source = dev.markforge.feature.latex.project.DocumentTreeNode.fromTree(appContext, treeUri)
            val (rel, stats) = store.importFolder(p, folder, source)
            refreshTree()
            say("Added $rel/: ${stats.summary()}." + if (stats.skipped.isNotEmpty()) " Skipped: " + stats.skipped.take(3).joinToString() else "")
        } finally {
            _state.update { it.copy(busy = null) }
        }
    }

    fun insertGraphics(imageRel: String) {
        val open = _state.value.openFile ?: return
        if (!open.endsWith(".tex")) return
        insertText(GraphicsPath.includeCommand(open, imageRel))
    }

    fun exportPdf(target: Uri) = fileOp { _ ->
        val src = _state.value.pdfPath?.let(::File)?.takeIf { it.isFile } ?: return@fileOp say("Compile first to create the PDF.")
        appContext.contentResolver.openOutputStream(target)?.use { out -> src.inputStream().use { it.copyTo(out) } }
        say("Exported ${src.name}.")
    }

    fun exportZip(target: Uri) = fileOp { p ->
        saveNow()
        appContext.contentResolver.openOutputStream(target)?.use { store.exportZip(p, it) }
        say("Exported ${p.name}.zip")
    }

    fun messageShown() = _state.update { it.copy(message = null) }

    private fun say(msg: String) = _state.update { it.copy(message = msg) }

    private fun joinPath(folder: String, name: String): String {
        val f = folder.trim('/')
        return if (f.isEmpty()) name.trim('/') else "$f/${name.trim('/')}"
    }

    private fun fileOp(block: suspend (LatexProject) -> Unit) {
        val p = _state.value.project ?: return
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { block(p) } }.onFailure { say(it.message ?: "Something went wrong.") }
        }
    }

    private fun displayName(uri: Uri): String? = ZipSupport.displayName(appContext, uri)

    private fun readUri(uri: Uri): Pair<String, ByteArray>? = runCatching {
        val resolver = appContext.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file"
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        name to bytes
    }.getOrNull()

    override fun onCleared() {
        // Last-chance save when leaving the project.
        val s = _state.value
        val p = s.project
        val rel = s.openFile
        if (p != null && rel != null && s.dirty) runCatching { store.write(p, rel, s.editor.text) }
    }

}

/** "8.4 s", "1 min 05 s". */
internal fun formatDuration(ms: Long): String {
    val seconds = ms / 1000.0
    if (seconds < 60) return "%.1f s".format(seconds)
    val total = (ms / 1000).toInt()
    return "%d min %02d s".format(total / 60, total % 60)
}

/** At most this many download-and-recompile rounds per compile (acmart needs about five). */
private const val MAX_FETCH_ROUNDS = 12
