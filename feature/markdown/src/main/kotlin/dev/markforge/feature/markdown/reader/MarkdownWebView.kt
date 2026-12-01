package dev.markforge.feature.markdown.reader

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import dev.markforge.feature.markdown.render.RenderInfo
import dev.markforge.feature.markdown.render.Toc
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

private const val READER_URL = "file:///android_asset/reader/reader.html"

/** Imperative handle for the reader page (scroll, search, print). */
class ReaderController {
    internal var webView: WebView? = null

    fun scrollToHeading(id: String) {
        webView?.evaluateJavascript("MF.scrollToHeading(${Json.encodeToString(String.serializer(), id)})", null)
    }

    fun find(query: String) {
        val wv = webView ?: return
        if (query.isBlank()) wv.clearMatches() else wv.findAllAsync(query)
    }

    fun findNext(forward: Boolean) {
        webView?.findNext(forward)
    }

    fun clearFind() {
        webView?.clearMatches()
    }

    /** Opens the system print dialog, where "Save as PDF" exports the rendered document. */
    fun exportPdf(context: Context, title: String): Boolean {
        val wv = webView ?: return false
        val pm = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return false
        val name = title.ifBlank { "MarkForge" }
        pm.print(name, wv.createPrintDocumentAdapter(name), PrintAttributes.Builder().build())
        return true
    }
}

private class PageState(val onInfo: (String) -> Unit) {
    var ready = false
    var renderedPayload: String? = null
    var appliedStyle: String? = null
    var pendingPayload: String? = null
    var pendingStyle: String? = null

    fun flush(wv: WebView) {
        if (!ready) return
        val payload = pendingPayload
        if (payload != null && payload != renderedPayload) {
            wv.evaluateJavascript("MF.render($payload)") { result ->
                if (!result.isNullOrBlank() && result != "null") onInfo(result)
            }
            renderedPayload = payload
            appliedStyle = null
        }
        val style = pendingStyle
        if (style != null && style != appliedStyle) {
            wv.evaluateJavascript("MF.applyStyle($style)", null)
            appliedStyle = style
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MarkdownWebView(
    payloadJson: String?,
    styleJson: String,
    backgroundArgb: Int,
    controller: ReaderController,
    onRendered: (RenderInfo) -> Unit,
    onScrollProgress: (Float) -> Unit,
    onFindResult: (current: Int, total: Int) -> Unit,
    onCodeCopied: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rendered by rememberUpdatedState(onRendered)
    val progress by rememberUpdatedState(onScrollProgress)
    val findResult by rememberUpdatedState(onFindResult)
    val copied by rememberUpdatedState(onCodeCopied)
    val page = remember {
        PageState { json ->
            val info = Toc.parseInfo(json)
            android.util.Log.i("MarkForgeReader", "rendered via evaluateJavascript: ${info.toc.size} headings, ${info.math} math, ${info.words} words")
            rendered(info)
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            val main = Handler(Looper.getMainLooper())
            WebView(context).apply {
                setBackgroundColor(backgroundArgb)
                isVerticalScrollBarEnabled = true
                overScrollMode = WebView.OVER_SCROLL_NEVER
                settings.javaScriptEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.domStorageEnabled = false
                settings.setSupportZoom(false)
                settings.builtInZoomControls = false
                addJavascriptInterface(
                    object {
                        @JavascriptInterface
                        fun onRendered(json: String) {
                            val info = Toc.parseInfo(json)
                            android.util.Log.i("MarkForgeReader", "rendered via bridge: ${info.toc.size} headings")
                            main.post { rendered(info) }
                        }

                        @JavascriptInterface
                        fun copyCode(text: String) {
                            main.post {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("code", text))
                                copied()
                            }
                        }

                        @JavascriptInterface
                        fun onTypeset() = Unit

                        @JavascriptInterface
                        fun onError(message: String) = Unit
                    },
                    "MarkForge",
                )
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String?) {
                        page.ready = true
                        page.flush(view)
                    }

                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        val url = request.url
                        if (url.toString().startsWith("file:///android_asset/reader/")) return false
                        if (url.scheme in setOf("http", "https", "mailto", "tel")) {
                            try {
                                view.context.startActivity(Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            } catch (_: ActivityNotFoundException) {
                                // No app can open this link; ignore the tap.
                            }
                        }
                        return true
                    }
                }
                setFindListener { active, total, done -> if (done) findResult(if (total == 0) 0 else active + 1, total) }
                setOnScrollChangeListener { v, _, y, _, _ ->
                    val wv = v as WebView
                    val max = wv.contentHeight * wv.resources.displayMetrics.density - wv.height
                    progress(if (max <= 0f) 1f else (y / max).coerceIn(0f, 1f))
                }
                controller.webView = this
                loadUrl(READER_URL)
            }
        },
        update = { wv ->
            wv.setBackgroundColor(backgroundArgb)
            page.pendingPayload = payloadJson
            page.pendingStyle = styleJson
            page.flush(wv)
        },
    )

    DisposableEffect(controller) {
        onDispose {
            controller.webView?.let {
                it.stopLoading()
                it.removeJavascriptInterface("MarkForge")
                it.destroy()
            }
            controller.webView = null
        }
    }

}
