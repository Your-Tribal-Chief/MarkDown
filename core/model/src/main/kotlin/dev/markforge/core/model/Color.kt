package dev.markforge.core.model

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** WCAG contrast helpers that work on ARGB longs. */
object ColorMath {
    fun relativeLuminance(argb: Long): Double {
        fun channel(shift: Int): Double {
            val c = ((argb shr shift) and 0xFF).toDouble() / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }

    fun contrastRatio(a: Long, b: Long): Double {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    fun toHex(argb: Long): String = "#%06X".format(argb and 0xFFFFFF)

    /** Parses `#RRGGBB` or `#AARRGGBB`; returns null for anything else. */
    fun parseHex(hex: String): Long? {
        val s = hex.trim().removePrefix("#")
        return when (s.length) {
            6 -> s.toLongOrNull(16)?.let { 0xFF000000 or it }
            8 -> s.toLongOrNull(16)
            else -> null
        }
    }
}
