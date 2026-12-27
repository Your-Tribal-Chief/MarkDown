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
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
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
 * running on the phone's CPU in a Web Worker of a hidden WebView. No network is used: the engine,
 * TeX Live data and PGF/TikZ are served from the APK's assets, and the project's files from its
 * folder.
 *
 * There is no time limit on a compile (unlike hosted services): a long book or a TikZ-heavy deck
 * runs until it is done, and [cancel] stops it at once. Documents that outgrow TeX's default
 * memory are recompiled with larger limits automatically (markforge_tex.js).
 */
class TexEngine(private val appContext: Context, val packages: TexPackages) {
    private val main = Handler(Looper.getMainLooper())
    private val _status = MutableStateFlow<EngineStatus>(EngineStatus.Idle)
    val status: StateFlow<EngineStatus> = _status.asStateFlow()
    private val _progress = MutableStateFlow<String?>(null)
    val progress: StateFlow<String?> = _progress.asStateFlow()

    /** Last lines the engine printed (JS console, loader progress, errors), for diagnostics. */
    private val recent = ArrayDeque<String>()

    fun recentLog(): List<String> = synchronized(recent) { recent.toList() }

    private fun note(line: String) {
        // BusyTeX repeats "still waiting on run dependencies" every 10 s while a package loads;
        // keep it out of the short diagnostics buffer so it can't push out the real cause.
        if (line.contains("still waiting on run dependencies") || line.contains("stderr: dependency:") || line.contains("(end of list)")) {
            android.util.Log.d(TAG, line)
            // Keep each distinct "dependency: …" once: it names the package that is stuck.
            if (!line.contains("dependency:") || synchronized(recent) { recent.any { it == line.take(300) } }) return
        }
        android.util.Log.i(TAG, line)
        synchronized(recent) {
            recent.addLast(line.take(300))
            while (recent.size > 80) recent.removeFirst()
        }
    }

    private var webView: WebView? = null
    /** The view the engine was last attached to, so it can be restarted in place. */
    private var host: FrameLayout? = null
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
            // Packages downloaded on the phone (TexPackages), mounted as an extra TEXMF tree.
            .addPathHandler("/extra/", WebViewAssetLoader.PathHandler { path ->
                if (path == ".bundle") WebResourceResponse("application/octet-stream", null, packages.bundleStream()) else null
            })
            .build()
    }

    /** Puts the engine's WebView into [host] (it must be in a window for JS to run reliably). */
    @SuppressLint("SetJavaScriptEnabled")
    @MainThread
    fun attach(host: FrameLayout) {
        this.host = host
        val wv = webView ?: WebView(appContext).also { wv ->
            wv.settings.javaScriptEnabled = true
            wv.settings.allowFileAccess = false
            wv.settings.allowContentAccess = false
            // Don't touch blockNetworkLoads: setting it to false throws a SecurityException in apps
            // without the INTERNET permission. Every request is answered by shouldInterceptRequest
            // below (assets, the project folder, or a 404), so nothing ever reaches the network.
            wv.addJavascriptInterface(Bridge(), "MarkForgeEngine")
            // Keep compiling at full priority while the user looks at another app.
            wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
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
                    // Usually the system reclaiming memory from a very large compile. Start a fresh
                    // engine right away so the next compile just works.
                    teardown("Android stopped the TeX engine (the phone ran low on memory). Close other apps and compile again.", restart = true)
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
            watch(wv)
            wv.loadUrl("https://appassets.androidplatform.net/assets/tex/engine.html")
        }
        (wv.parent as? ViewGroup)?.removeView(wv)
        host.addView(wv, FrameLayout.LayoutParams(1, 1))
    }

    /** Counts the page's heartbeats ([Bridge.onAlive]). */
    @Volatile private var beats = 0
    private var restarts = 0

    /**
     * Starts the engine over when it hangs while starting: its page shows no sign of life for 90
     * seconds, or it isn't ready after six minutes. (Checks stop while Android has the app frozen,
     * so time in the background doesn't count.)
     */
    @MainThread
    private fun watch(wv: WebView) {
        var seen = beats
        var silent = 0
        var checks = 0
        val check = object : Runnable {
            override fun run() {
                if (webView !== wv) return
                if (_status.value !is EngineStatus.Loading) {
                    if (_status.value is EngineStatus.Ready) restarts = 0
                    return
                }
                checks++
                silent = if (beats == seen) silent + 1 else 0
                seen = beats
                if (silent >= 9 || checks >= 36) {
                    note("engine start hung (${if (silent >= 9) "no sign of life" else "never ready"}), restart ${restarts + 1}")
                    if (restarts++ < 3) teardown(null, restart = true)
                    else teardown("The TeX engine didn't start. Close other apps, then tap Restart engine.")
                    return
                }
                main.postDelayed(this, 10_000)
            }
        }
        main.postDelayed(check, 10_000)
    }

    @MainThread
    fun detach(host: FrameLayout) {
        webView?.let { if (it.parent === host) host.removeView(it) }
        if (this.host === host) this.host = null
    }

    /** Stops the compile in progress at once (the engine restarts itself, ready for the next one). */
    fun cancel() {
        main.post {
            val wv = webView
            if (wv != null) {
                wv.evaluateJavascript("mfCancel()", null)
            } else {
                pending?.done?.complete("""{"exitCode":-1,"stopped":true,"error":"Compilation stopped."}""")
            }
        }
    }

    /** Throws the engine away and starts a new one (after a crash, or when the user asks). */
    fun restart() {
        _status.value = EngineStatus.Loading
        teardown(null, restart = true)
    }

    /** Compiles [mainFile] in [dir]; writes <main>.pdf and <main>.log next to it on success. */
    suspend fun compile(dir: File, entries: List<CompileManifest.Entry>, mainFile: String, maxPasses: Int = 5, preamble: String = "", stopOnMissing: Boolean = false): CompileResult = mutex.withLock {
        val started = System.currentTimeMillis()
        // Starting the engine (loading TeX Live into memory) takes a while on slow phones.
        withTimeoutOrNull(10 * 60_000L) { status.first { it is EngineStatus.Ready || it is EngineStatus.Failed || it is EngineStatus.Idle } }
        when (val s = status.value) {
            is EngineStatus.Failed -> return@withLock failure(s.message, started)
            EngineStatus.Idle -> return@withLock failure("Open a LaTeX project to start the TeX engine.", started)
            EngineStatus.Loading -> return@withLock failure("The TeX engine is still starting. Try again in a moment.", started)
            else -> Unit
        }
        val stem = mainFile.substringBeforeLast('.')
        val pdf = File(dir, "$stem.pdf")
        val job = Job(jobs.incrementAndGet(), File(dir, "$stem.pdf.part"))
        projectDir = dir.canonicalFile
        pending = job
        _progress.value = "Compiling"
        val manifest = CompileManifest.toJson(entries, mainFile, maxPasses, packages.files(), packages.version(), preamble, stopOnMissing)
        withContext(Dispatchers.Main) {
            webView?.evaluateJavascript("mfCompile(${job.id}, ${Json.encodeToString(String.serializer(), manifest)})", null)
                ?: job.done.complete("""{"exitCode":-1,"error":"The TeX engine isn't running."}""")
        }
        // No time limit: large documents take as long as they take. cancel() ends it early.
        val raw = try {
            job.done.await()
        } catch (e: kotlinx.coroutines.CancellationException) {
            // The screen that asked for this compile is gone: don't leave TeX running.
            cancel()
            throw e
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
        val stopped = o["stopped"]?.jsonPrimitive?.content == "true"
        val tier = o["limitsTier"]?.jsonPrimitive?.intOrNull ?: 0
        if (tier > 0) note("compiled with larger TeX memory (tier $tier)")
        if (exit != 0 && pdfBytes > 0) note("PDF made despite errors in the document")
        val ok = pdfBytes > 0 && job.partFile.length() == pdfBytes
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
            passes = o["passes"]?.jsonPrimitive?.intOrNull ?: 0,
            durationMs = System.currentTimeMillis() - started,
            stopped = stopped,
            partial = o["stoppedOnMissing"]?.jsonPrimitive?.content == "true",
        )
    }

    private fun failure(message: String, started: Long) = CompileResult(
        success = false, pdfPath = null, log = message,
        diagnostics = listOf(dev.markforge.core.model.CompileError(message, dev.markforge.core.model.Severity.ERROR)),
        passes = 0, durationMs = System.currentTimeMillis() - started,
    )

    private fun teardown(message: String?, restart: Boolean = false) {
        main.post {
            webView?.let {
                (it.parent as? ViewGroup)?.removeView(it)
                it.destroy()
            }
            webView = null
            val text = message ?: "The TeX engine was restarted."
            pending?.done?.complete("""{"exitCode":-1,"error":${Json.encodeToString(String.serializer(), text)}}""")
            val h = host
            when {
                restart && h != null -> attach(h) // a new WebView: status goes to Loading, then Ready
                restart && message == null -> _status.value = EngineStatus.Idle // starts on the next attach
                else -> _status.value = EngineStatus.Failed(text)
            }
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
        fun onAlive() {
            beats++
        }

        @JavascriptInterface
        fun onRestarting() {
            note("engine restarting")
            _status.value = EngineStatus.Loading
            _progress.value = "Restarting the TeX engine"
        }

        @JavascriptInterface
        fun onPrint(message: String) {
            note("tex: $message")
            if (pending == null) return
            Regex("^pass (\\d+)").find(message)?.let { _progress.value = "Running pdfLaTeX, pass ${it.groupValues[1]}" }
            if (message.startsWith("retrying")) _progress.value = "Loading more TeX packages"
            if (message.startsWith("large document")) _progress.value = "Large document: giving TeX more memory and compiling again"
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

    /**
     * Serves assets with correct MIME types (WebAssembly.compileStreaming needs application/wasm).
     * The engine and the TeX Live packages are stored Brotli-compressed (<name>.br, about 14 MB
     * smaller than the APK's own compression) and decompressed here as the WebView reads them.
     */
    private inner class AssetHandler(private val context: Context) : WebViewAssetLoader.PathHandler {
        override fun handle(path: String): WebResourceResponse? {
            if (!path.startsWith("tex/") || path.contains("..")) return null
            val stream = runCatching { context.assets.open(path) }.getOrNull()
                ?: runCatching {
                    TimedStream(org.brotli.dec.BrotliInputStream(context.assets.open("$path.br"), 1 shl 16), path.substringAfterLast('/'))
                }.onFailure { note("couldn't open $path.br: $it") }.getOrNull()
                ?: return null
            val size = sizes[path.removePrefix("tex/")]
            return if (size == null) WebResourceResponse(mimeOf(path), null, stream)
            else WebResourceResponse(mimeOf(path), null, 200, "OK", mapOf("X-MF-Size" to size), stream)
        }

        /** Uncompressed sizes of the large assets (trim_bundle.py). */
        private val sizes: Map<String, String> by lazy {
            runCatching { context.assets.open("tex/sizes.txt").bufferedReader().readLines().associate { it.substringBefore('\t') to it.substringAfter('\t').trim() } }.getOrDefault(emptyMap())
        }
    }

    /** Notes how long decompressing an asset took (visible in the engine log and logcat). */
    private inner class TimedStream(input: java.io.InputStream, private val name: String) : java.io.FilterInputStream(input) {
        private val started = System.currentTimeMillis()
        private var bytes = 0L
        private var reported = false

        init {
            note("serving $name from Brotli")
        }

        override fun read(): Int {
            val r = try {
                super.read()
            } catch (e: RuntimeException) {
                throw failed(e)
            }
            if (r >= 0) bytes++
            return r
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = try {
                super.read(b, off, len)
            } catch (e: RuntimeException) {
                throw failed(e)
            }
            if (n > 0) bytes += n
            return n
        }

        /** The decoder reports corrupt data as a RuntimeException; the WebView expects an IOException. */
        private fun failed(e: RuntimeException): java.io.IOException {
            note("reading $name failed after %.1f MB: $e".format(bytes / 1e6))
            return java.io.IOException("Couldn't decompress $name: ${e.message}", e)
        }

        override fun close() {
            if (!reported) {
                reported = true
                note("served $name: %.1f MB from Brotli in %d ms".format(bytes / 1e6, System.currentTimeMillis() - started))
            }
            super.close()
        }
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
