package dev.markforge.feature.latex.engine

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.annotation.MainThread
import androidx.webkit.WebViewAssetLoader
import dev.markforge.core.data.util.PathSanitizer
import dev.markforge.core.model.CompileResult
import dev.markforge.feature.latex.log.TexLogParser
import dev.markforge.feature.latex.project.CompileManifest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicInteger

sealed interface EngineStatus {
    data object Idle : EngineStatus
    data object Loading : EngineStatus
    data object Ready : EngineStatus
    data class Failed(val message: String) : EngineStatus
}

/**
 * The on-device LaTeX compiler: TeX Live 2023 pdfTeX + bibtex8 compiled to WebAssembly (BusyTeX),
 * running on the phone's CPU inside a hidden WebView. No network is used: the engine, TeX Live
 * data and PGF/TikZ are served from the APK's assets, and the project's files from its folder.
 */
class TexEngine(private val appContext: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val _status = MutableStateFlow<EngineStatus>(EngineStatus.Idle)
    val status: StateFlow<EngineStatus> = _status.asStateFlow()
    private val _progress = MutableStateFlow<String?>(null)
    val progress: StateFlow<String?> = _progress.asStateFlow()

    /** Last lines the engine printed (JS console, loader progress, errors), for diagnostics. */
    private val recent = ArrayDeque<String>()

    fun recentLog(): List<String> = synchronized(recent) { recent.toList() }

    private fun note(line: String) {
        android.util.Log.i(TAG, line)
        synchronized(recent) {
            recent.addLast(line.take(300))
            while (recent.size > 80) recent.removeFirst()
        }
    }

    private var webView: WebView? = null
    @Volatile private var projectDir: File? = null
    private val jobs = AtomicInteger(0)
    private val mutex = Mutex()
    @Volatile private var pending: Job? = null

    private class Job(val id: Int, val partFile: File) {
        val done = CompletableDeferred<String>()
        @Volatile var out: FileOutputStream? = null
    }

    private val loader by lazy {
        WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", AssetHandler(appContext))
            .addPathHandler("/project/", ProjectHandler { projectDir })
            .build()
    }

    /** Puts the engine's WebView into [host] (it must be in a window for JS to run reliably). */
    @SuppressLint("SetJavaScriptEnabled")
    @MainThread
    fun attach(host: FrameLayout) {
        val wv = webView ?: WebView(appContext).also { wv ->
            wv.settings.javaScriptEnabled = true
            wv.settings.allowFileAccess = false
            wv.settings.allowContentAccess = false
            // Don't touch blockNetworkLoads: setting it to false throws a SecurityException in apps
            // without the INTERNET permission. Every request is answered by shouldInterceptRequest
            // below (assets, the project folder, or a 404), so nothing ever reaches the network.
            wv.addJavascriptInterface(Bridge(), "MarkForgeEngine")
            wv.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                    loader.shouldInterceptRequest(request.url) ?: WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), null)

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
                    note("load error ${error.errorCode} ${error.description} for ${request.url}")
                }

                override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                    note("HTTP ${response.statusCode} for ${request.url}")
                }

                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    note("renderer gone (crash=${detail.didCrash()})")
                    // Usually the system reclaiming memory from a very large compile.
                    teardown("The TeX engine was stopped by Android (low memory). Close other apps and compile again.")
                    return true
                }
            }
            wv.webChromeClient = object : android.webkit.WebChromeClient() {
                override fun onConsoleMessage(message: android.webkit.ConsoleMessage): Boolean {
                    note("console ${message.messageLevel()}: ${message.message()} (${message.sourceId().substringAfterLast('/')}:${message.lineNumber()})")
                    return true
                }
            }
            webView = wv
            note("engine WebView created, loading engine.html")
            _status.value = EngineStatus.Loading
            _progress.value = "Loading TeX Live into memory"
            wv.loadUrl("https://appassets.androidplatform.net/assets/tex/engine.html")
        }
        (wv.parent as? ViewGroup)?.removeView(wv)
        host.addView(wv, FrameLayout.LayoutParams(1, 1))
    }

    @MainThread
    fun detach(host: FrameLayout) {
        webView?.let { if (it.parent === host) host.removeView(it) }
    }

    /** Compiles [mainFile] in [dir]; writes <main>.pdf and <main>.log next to it on success. */
    suspend fun compile(dir: File, entries: List<CompileManifest.Entry>, mainFile: String, maxPasses: Int = 4): CompileResult = mutex.withLock {
        val started = System.currentTimeMillis()
        withTimeout(4 * 60_000) { status.first { it is EngineStatus.Ready || it is EngineStatus.Failed || it is EngineStatus.Idle } }
        when (val s = status.value) {
            is EngineStatus.Failed -> return@withLock failure(s.message, started)
            EngineStatus.Idle -> return@withLock failure("Open a LaTeX project to start the TeX engine.", started)
            else -> Unit
        }
        val stem = mainFile.substringBeforeLast('.')
        val pdf = File(dir, "$stem.pdf")
        val job = Job(jobs.incrementAndGet(), File(dir, "$stem.pdf.part"))
        projectDir = dir.canonicalFile
        pending = job
        _progress.value = "Compiling"
        val manifest = CompileManifest.toJson(entries, mainFile, maxPasses)
        withContext(Dispatchers.Main) {
            webView?.evaluateJavascript("mfCompile(${job.id}, ${Json.encodeToString(String.serializer(), manifest)})", null)
                ?: job.done.complete("""{"exitCode":-1,"error":"The TeX engine isn't running."}""")
        }
        val raw = try {
            withTimeout(10 * 60_000) { job.done.await() }
        } catch (e: Exception) {
            """{"exitCode":-1,"error":"Compilation took longer than 10 minutes and was stopped."}"""
        } finally {
            pending = null
            _progress.value = null
            runCatching { job.out?.close() }
        }
        val o = Json.parseToJsonElement(raw).jsonObject
        val exit = o["exitCode"]?.jsonPrimitive?.intOrNull ?: -1
        val pdfBytes = o["pdfBytes"]?.jsonPrimitive?.longOrNull ?: 0L
        val log = o["log"]?.jsonPrimitive?.content.orEmpty()
        val fullLog = o["fullLog"]?.jsonPrimitive?.content.orEmpty()
        val error = o["error"]?.jsonPrimitive?.content
        val ok = exit == 0 && pdfBytes > 0 && job.partFile.length() == pdfBytes
        if (ok) {
            pdf.delete()
            if (!job.partFile.renameTo(pdf)) job.partFile.copyTo(pdf, overwrite = true).also { job.partFile.delete() }
        } else {
            job.partFile.delete()
        }
        runCatching { File(dir, "$stem.log").writeText(fullLog.ifEmpty { log }) }
        val diagnostics = TexLogParser.parse(log).ifEmpty {
            if (!ok && error != null) listOf(dev.markforge.core.model.CompileError(error, dev.markforge.core.model.Severity.ERROR)) else emptyList()
        }
        CompileResult(
            success = ok,
            pdfPath = if (ok) pdf.absolutePath else null,
            log = fullLog.ifEmpty { log },
            diagnostics = diagnostics,
            passes = o["passes"]?.jsonPrimitive?.int ?: 0,
            durationMs = System.currentTimeMillis() - started,
        )
    }

    private fun failure(message: String, started: Long) = CompileResult(
        success = false, pdfPath = null, log = message,
        diagnostics = listOf(dev.markforge.core.model.CompileError(message, dev.markforge.core.model.Severity.ERROR)),
        passes = 0, durationMs = System.currentTimeMillis() - started,
    )

    private fun teardown(message: String) {
        main.post {
            webView?.let {
                (it.parent as? ViewGroup)?.removeView(it)
                it.destroy()
            }
            webView = null
            _status.value = EngineStatus.Failed(message)
            pending?.done?.complete("""{"exitCode":-1,"error":${Json.encodeToString(String.serializer(), message)}}""")
        }
    }

    /** After a failure, the next attach() starts a fresh engine. */
    fun reset() {
        if (_status.value is EngineStatus.Failed && webView == null) _status.value = EngineStatus.Idle
    }

    private inner class Bridge {
        @JavascriptInterface
        fun onReady() {
            note("engine ready")
            _status.value = EngineStatus.Ready
            _progress.value = null
        }

        @JavascriptInterface
        fun onFailed(message: String) {
            note("engine failed: $message")
            _status.value = EngineStatus.Failed("The TeX engine couldn't start: $message")
        }

        @JavascriptInterface
        fun onPrint(message: String) {
            note("tex: $message")
            if (pending == null) return
            Regex("pass (\\d+)").find(message)?.let { _progress.value = "Running pdfLaTeX, pass ${it.groupValues[1]}" }
            if (message.startsWith("retrying")) _progress.value = "Loading more TeX packages"
        }

        @JavascriptInterface
        fun onPdfChunk(jobId: Int, index: Int, @Suppress("UNUSED_PARAMETER") total: Int, base64: String) {
            val job = pending?.takeIf { it.id == jobId } ?: return
            if (index == 0) {
                job.partFile.delete()
                job.out = FileOutputStream(job.partFile)
            }
            job.out?.write(Base64.decode(base64, Base64.DEFAULT))
        }

        @JavascriptInterface
        fun onResult(jobId: Int, json: String) {
            val job = pending?.takeIf { it.id == jobId } ?: return
            runCatching { job.out?.close() }
            job.out = null
            job.done.complete(json)
        }
    }

    /** Serves assets with correct MIME types (WebAssembly.compileStreaming needs application/wasm). */
    private class AssetHandler(private val context: Context) : WebViewAssetLoader.PathHandler {
        override fun handle(path: String): WebResourceResponse? = runCatching {
            if (!path.startsWith("tex/") || path.contains("..")) return null
            WebResourceResponse(mimeOf(path), null, context.assets.open(path))
        }.getOrNull()
    }

    /** Serves the files of the project being compiled, and nothing outside it. */
    private class ProjectHandler(private val dir: () -> File?) : WebViewAssetLoader.PathHandler {
        override fun handle(path: String): WebResourceResponse? {
            val root = dir() ?: return null
            val file = PathSanitizer.resolveInside(root, path)?.takeIf { it.isFile } ?: return null
            return WebResourceResponse(mimeOf(file.name), null, FileInputStream(file))
        }
    }

    companion object {
        const val TAG = "MarkForgeTex"

        fun mimeOf(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
            "wasm" -> "application/wasm"
            "js" -> "text/javascript"
            "json" -> "application/json"
            "html" -> "text/html"
            "css" -> "text/css"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "pdf" -> "application/pdf"
            "tex", "bib", "sty", "cls", "txt", "bst" -> "text/plain"
            else -> "application/octet-stream"
        }
    }
}
