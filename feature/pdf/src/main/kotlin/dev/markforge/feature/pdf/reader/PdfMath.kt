package dev.markforge.feature.pdf.reader

import kotlin.math.ceil
import kotlin.math.sqrt

/** Page size in PDF points (1/72 inch). */
data class PageSize(val width: Int, val height: Int) {
    val aspect: Float get() = if (height <= 0) 0.7071f else width.toFloat() / height
}

/** Continuous-scroll geometry: where every page starts, and which page is at a scroll position. */
class PageLayout(sizes: List<PageSize>, widthPx: Float, gapPx: Float) {
    val heights: FloatArray = FloatArray(sizes.size) { i -> widthPx / sizes[i].aspect.coerceAtLeast(0.05f) }
    val offsets: FloatArray = FloatArray(sizes.size).also { o ->
        var y = 0f
        for (i in sizes.indices) {
            o[i] = y
            y += heights[i] + gapPx
        }
    }
    val totalHeight: Float = if (sizes.isEmpty()) 0f else offsets.last() + heights.last()

    /** Page whose area contains [y] (binary search; clamps to the first/last page). */
    fun pageAt(y: Float): Int {
        if (offsets.isEmpty()) return 0
        var lo = 0
        var hi = offsets.size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (offsets[mid] <= y) lo = mid else hi = mid - 1
        }
        return lo
    }
}

object ZoomMath {
    const val MIN = 1f
    const val MAX = 5f
    const val DOUBLE_TAP = 2.5f

    /** Largest bitmap we render for one page (ARGB_8888: 4 bytes per pixel → 40 MB). */
    const val MAX_PAGE_PIXELS = 10_000_000

    /** Render widths are rounded up to this step so nearby zoom levels share cached bitmaps. */
    const val WIDTH_STEP = 128

    fun clamp(zoom: Float): Float = if (zoom.isNaN()) MIN else zoom.coerceIn(MIN, MAX)

    fun doubleTapTarget(current: Float): Float = if (current > 1.05f) MIN else DOUBLE_TAP

    /** Bitmap width for a page shown [displayWidthPx] wide, capped by [maxPixels] and bucketed. */
    fun renderWidthPx(displayWidthPx: Int, page: PageSize, maxPixels: Int = MAX_PAGE_PIXELS): Int {
        if (displayWidthPx <= 0) return WIDTH_STEP
        val aspect = page.aspect.coerceAtLeast(0.05f)
        val capByPixels = sqrt(maxPixels * aspect).toInt()
        val wanted = minOf(displayWidthPx, capByPixels).coerceAtLeast(1)
        val bucketed = (ceil(wanted / WIDTH_STEP.toFloat()).toInt() * WIDTH_STEP)
        return if (bucketed > capByPixels) (capByPixels / WIDTH_STEP).coerceAtLeast(1) * WIDTH_STEP else bucketed
    }

    /** Keeps the same point under the finger when zoom changes: new scroll offset for one axis. */
    fun anchoredScroll(scroll: Float, focus: Float, oldZoom: Float, newZoom: Float): Float =
        ((scroll + focus) * (newZoom / oldZoom) - focus).coerceAtLeast(0f)

    /** Max pan for a page scaled by [scale] inside a container of [size] (centered scaling). */
    fun clampPan(offset: Float, scale: Float, size: Float): Float {
        val limit = (size * (scale - 1f) / 2f).coerceAtLeast(0f)
        return offset.coerceIn(-limit, limit)
    }
}

object PageJump {
    /** "12" → index 11. Accepts "p. 12", "12/40"; out-of-range clamps; nonsense → null. */
    fun parse(input: String, pageCount: Int): Int? {
        if (pageCount <= 0) return null
        val digits = Regex("\\d+").find(input.trim())?.value ?: return null
        val n = digits.toIntOrNull() ?: return pageCount - 1
        return (n - 1).coerceIn(0, pageCount - 1)
    }

    fun label(index: Int, pageCount: Int): String = "${(index + 1).coerceAtMost(pageCount)} of $pageCount"
}
