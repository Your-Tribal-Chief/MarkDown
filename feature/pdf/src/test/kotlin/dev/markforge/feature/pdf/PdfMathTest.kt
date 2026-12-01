package dev.markforge.feature.pdf

import dev.markforge.feature.pdf.reader.PageJump
import dev.markforge.feature.pdf.reader.PageLayout
import dev.markforge.feature.pdf.reader.PageSize
import dev.markforge.feature.pdf.reader.ZoomMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfMathTest {
    private val a4 = PageSize(595, 842)
    private val landscape = PageSize(842, 595)

    @Test fun layoutOffsetsAndLookup() {
        val layout = PageLayout(listOf(a4, landscape, a4), widthPx = 1000f, gapPx = 10f)
        assertEquals(1415.13f, layout.heights[0], 0.5f)
        assertEquals(706.65f, layout.heights[1], 0.5f)
        assertEquals(0f, layout.offsets[0], 0f)
        assertEquals(layout.heights[0] + 10f, layout.offsets[1], 0.01f)
        assertEquals(0, layout.pageAt(-50f))
        assertEquals(0, layout.pageAt(1000f))
        assertEquals(1, layout.pageAt(layout.offsets[1] + 1f))
        assertEquals(2, layout.pageAt(layout.totalHeight + 999f))
        assertEquals(0, PageLayout(emptyList(), 100f, 0f).pageAt(5f))
    }

    @Test fun zoomClampsAndDoubleTapToggles() {
        assertEquals(1f, ZoomMath.clamp(0.2f), 0f)
        assertEquals(5f, ZoomMath.clamp(40f), 0f)
        assertEquals(1f, ZoomMath.clamp(Float.NaN), 0f)
        assertEquals(ZoomMath.DOUBLE_TAP, ZoomMath.doubleTapTarget(1f), 0f)
        assertEquals(1f, ZoomMath.doubleTapTarget(3f), 0f)
    }

    @Test fun renderWidthIsBucketedAndMemoryCapped() {
        val w = ZoomMath.renderWidthPx(1000, a4)
        assertEquals(0, w % ZoomMath.WIDTH_STEP)
        assertTrue(w >= 1000)
        // 5x zoom on a 1440px screen would be 7200px wide; it must stay under the pixel budget.
        val huge = ZoomMath.renderWidthPx(7200, a4)
        val heightOfHuge = huge / a4.aspect
        assertTrue("pixels ${huge * heightOfHuge}", huge * heightOfHuge <= ZoomMath.MAX_PAGE_PIXELS * 1.001f)
        assertEquals(0, huge % ZoomMath.WIDTH_STEP)
        assertEquals(ZoomMath.WIDTH_STEP, ZoomMath.renderWidthPx(0, a4))
    }

    @Test fun anchoredScrollKeepsFocusPoint() {
        // Content point under the finger at x = scroll + focus = 300 must stay under the finger after 2x.
        val newScroll = ZoomMath.anchoredScroll(scroll = 100f, focus = 200f, oldZoom = 1f, newZoom = 2f)
        assertEquals(400f, newScroll, 0.001f)
        assertEquals(0f, ZoomMath.anchoredScroll(0f, 50f, 2f, 1f), 0f)
    }

    @Test fun panIsLimitedToTheScaledOverflow() {
        assertEquals(0f, ZoomMath.clampPan(300f, 1f, 1000f), 0f)
        assertEquals(500f, ZoomMath.clampPan(900f, 2f, 1000f), 0f)
        assertEquals(-500f, ZoomMath.clampPan(-900f, 2f, 1000f), 0f)
        assertEquals(120f, ZoomMath.clampPan(120f, 2f, 1000f), 0f)
    }

    @Test fun pageJumpParsing() {
        assertEquals(11, PageJump.parse("12", 40))
        assertEquals(11, PageJump.parse(" p. 12 ", 40))
        assertEquals(39, PageJump.parse("400", 40))
        assertEquals(0, PageJump.parse("0", 40))
        assertNull(PageJump.parse("abc", 40))
        assertNull(PageJump.parse("3", 0))
        assertEquals(39, PageJump.parse("99999999999999", 40))
        assertEquals("3 of 40", PageJump.label(2, 40))
    }
}
