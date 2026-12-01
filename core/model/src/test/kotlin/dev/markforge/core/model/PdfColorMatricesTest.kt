package dev.markforge.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PdfColorMatricesTest {
    private val white = 0xFFFFFFFFL
    private val black = 0xFF000000L
    private fun r(c: Long) = ((c shr 16) and 0xFF).toInt()
    private fun g(c: Long) = ((c shr 8) and 0xFF).toInt()
    private fun b(c: Long) = (c and 0xFF).toInt()
    private fun near(expected: Long, actual: Long, tol: Int = 2) {
        assertTrue(
            "expected #%06x got #%06x".format(expected and 0xFFFFFF, actual and 0xFFFFFF),
            abs(r(expected) - r(actual)) <= tol && abs(g(expected) - g(actual)) <= tol && abs(b(expected) - b(actual)) <= tol,
        )
    }

    @Test fun originalIsNoFilter() {
        assertNull(PdfColorMatrices.forConfig(PdfReadingConfig()))
        assertEquals(0xFF123456L, PdfColorMatrices.apply(null, 0xFF123456L))
    }

    @Test fun concatWithIdentityIsNoOp() {
        val s = PdfColorMatrices.sepia()
        assertTrue(PdfColorMatrices.concat(PdfColorMatrices.identity(), s).contentEquals(s))
        assertTrue(PdfColorMatrices.concat(s, PdfColorMatrices.identity()).contentEquals(s))
    }

    @Test fun sepiaMapsPaperAndInk() {
        val m = PdfColorMatrices.sepia()
        near(PdfColorMatrices.PAPER, PdfColorMatrices.apply(m, white))
        near(PdfColorMatrices.INK, PdfColorMatrices.apply(m, black))
    }

    @Test fun smartDarkInvertsBrightnessButKeepsHue() {
        val m = PdfColorMatrices.smartDark()
        near(PdfColorMatrices.DARK_BG, PdfColorMatrices.apply(m, white))
        near(PdfColorMatrices.DARK_FG, PdfColorMatrices.apply(m, black))
        val red = PdfColorMatrices.apply(m, 0xFFFF0000L)
        assertTrue("red stays red-dominant: #%06x".format(red and 0xFFFFFF), r(red) > g(red) + 60 && r(red) > b(red) + 60)
        val blue = PdfColorMatrices.apply(m, 0xFF0000FFL)
        assertTrue("blue stays blue-dominant", b(blue) > r(blue) && b(blue) > g(blue))
    }

    @Test fun hueRotateLeavesGraysAlone() {
        val m = PdfColorMatrices.hueRotate(137f)
        near(0xFF808080L, PdfColorMatrices.apply(m, 0xFF808080L), 1)
    }

    @Test fun nightAndCustomAreDuotones() {
        val night = PdfColorMatrices.forConfig(PdfReadingConfig(mode = PdfThemeMode.NIGHT))
        near(PdfColorMatrices.NIGHT_BG, PdfColorMatrices.apply(night, white))
        near(PdfColorMatrices.NIGHT_FG, PdfColorMatrices.apply(night, black))
        assertTrue(ColorContrast.contrastRatio(PdfColorMatrices.NIGHT_BG, PdfColorMatrices.NIGHT_FG) > 15)

        val cfg = PdfReadingConfig(mode = PdfThemeMode.CUSTOM, customBackground = 0xFF102030L, customText = 0xFFF0E0D0L)
        val custom = PdfColorMatrices.forConfig(cfg)
        near(0xFF102030L, PdfColorMatrices.apply(custom, white))
        near(0xFFF0E0D0L, PdfColorMatrices.apply(custom, black))
        // mid-gray lands between the two
        val mid = PdfColorMatrices.apply(custom, 0xFF808080L)
        assertTrue(r(mid) in 0x10..0xF0)
    }

    @Test fun alphaIsPreserved() {
        PdfThemeMode.entries.forEach { mode ->
            val m = PdfColorMatrices.forConfig(PdfReadingConfig(mode = mode)) ?: return@forEach
            assertEquals(mode.name, 1f, m[18], 0f)
            assertEquals(0f, m[15] + m[16] + m[17] + m[19], 0f)
        }
    }

    @Test fun configSerializes() {
        val cfg = PdfReadingConfig(PdfThemeMode.DARK, paging = PdfPagingMode.HORIZONTAL)
        val json = ThemeCodec.json.encodeToString(PdfReadingConfig.serializer(), cfg)
        assertEquals(cfg, ThemeCodec.json.decodeFromString(PdfReadingConfig.serializer(), json))
    }
}
