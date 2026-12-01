package dev.markforge.feature.pdf.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable

/**
 * One open PDF. PdfRenderer allows a single open page at a time, so every page access is
 * serialized through [lock]. Rendered bitmaps are kept in an LRU cache sized to a share of
 * the app's heap.
 */
class PdfDocumentSession private constructor(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
    val pageSizes: List<PageSize>,
) : Closeable {
    private val lock = Mutex()
    private var closed = false
    val pageCount: Int get() = pageSizes.size

    private val cache = object : LruCache<String, Bitmap>(cacheBytes()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    /** Best cached bitmap for a page at any width, for showing while a sharper one renders. */
    fun cachedAnyWidth(index: Int): Bitmap? =
        cache.snapshot().entries.filter { it.key.startsWith("$index@") }.maxByOrNull { it.value.width }?.value

    suspend fun render(index: Int, widthPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (index !in pageSizes.indices) return@withContext null
        val key = "$index@$widthPx"
        cache.get(key)?.let { return@withContext it }
        lock.withLock {
            if (closed) return@withLock null
            cache.get(key) ?: runCatching {
                renderer.openPage(index).use { page ->
                    val w = widthPx.coerceAtLeast(1)
                    val h = (w.toLong() * page.height / page.width.coerceAtLeast(1)).toInt().coerceAtLeast(1)
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                        it.eraseColor(android.graphics.Color.WHITE)
                        page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            }.getOrNull()?.also { cache.put(key, it) }
        }
    }

    override fun close() {
        closed = true
        cache.evictAll()
        runCatching { renderer.close() }
        runCatching { pfd.close() }
    }

    companion object {
        private fun cacheBytes(): Int = (Runtime.getRuntime().maxMemory() / 4).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

        /** Opens [uri]; reads every page's size up front so scrolling never jumps. */
        suspend fun open(context: Context, uri: Uri): PdfDocumentSession = withContext(Dispatchers.IO) {
            val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                ?: throw IllegalStateException("Couldn't open this PDF.")
            val renderer = try {
                PdfRenderer(pfd)
            } catch (e: SecurityException) {
                pfd.close()
                throw IllegalStateException("This PDF is password-protected. MarkForge can't open protected PDFs yet.", e)
            } catch (e: Exception) {
                pfd.close()
                throw IllegalStateException("This file isn't a readable PDF.", e)
            }
            val sizes = (0 until renderer.pageCount).map { i -> renderer.openPage(i).use { PageSize(it.width, it.height) } }
            PdfDocumentSession(pfd, renderer, sizes)
        }
    }
}
