package dev.markforge.feature.markdown.render

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
data class TocEntry(val level: Int, val text: String, val id: String)

/** What the reader page reports back after rendering. */
@Serializable
data class RenderInfo(
    val toc: List<TocEntry> = emptyList(),
    val words: Int = 0,
    val math: Int = 0,
    val diagrams: Int = 0,
)

/** A heading positioned for display in the contents sheet. */
data class TocItem(val entry: TocEntry, val depth: Int)

object Toc {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    fun parseInfo(raw: String): RenderInfo = runCatching { json.decodeFromString(RenderInfo.serializer(), raw) }
        .getOrDefault(RenderInfo())

    fun parseEntries(raw: String): List<TocEntry> =
        runCatching { json.decodeFromString(ListSerializer(TocEntry.serializer()), raw) }.getOrDefault(emptyList())

    /** Indents relative to the shallowest heading present, and never jumps more than one level at a time. */
    fun layout(entries: List<TocEntry>): List<TocItem> {
        val valid = entries.filter { it.level in 1..6 && it.text.isNotBlank() }
        if (valid.isEmpty()) return emptyList()
        val base = valid.minOf { it.level }
        var previous = 0
        return valid.map { e ->
            val depth = (e.level - base).coerceAtMost(previous + 1).coerceAtLeast(0)
            previous = depth
            TocItem(e, depth)
        }
    }
}

/** Heading extraction straight from Markdown source (used to suggest a file name for pasted notes). */
object HeadingExtractor {
    data class Heading(val level: Int, val text: String)

    private val atx = Regex("^ {0,3}(#{1,6})(?:[ \\t]+(.*?))?(?:[ \\t]+#+)?[ \\t]*$")
    private val fence = Regex("^[ \\t]*(`{3,}|~{3,})")
    private val setext1 = Regex("^ {0,3}=+[ \\t]*$")
    private val setext2 = Regex("^ {0,3}-+[ \\t]*$")
    private val blockStart = Regex("^ {0,3}([#>*+-]|\\d+[.)]|\\||```|~~~)")

    fun headings(markdown: String): List<Heading> {
        val lines = markdown.replace("\r\n", "\n").split('\n')
        val result = mutableListOf<Heading>()
        var fenceMarker: String? = null
        // True when the current line can start a paragraph (start of file, after a blank line, a fence or a heading).
        var paragraphStart = true
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val f = fence.find(line)
            if (fenceMarker != null) {
                if (f != null && f.groupValues[1][0] == fenceMarker[0] && f.groupValues[1].length >= fenceMarker.length &&
                    line.trim().all { it == fenceMarker[0] }
                ) {
                    fenceMarker = null
                    paragraphStart = true
                }
                i++
                continue
            }
            if (f != null) {
                fenceMarker = f.groupValues[1]
                i++
                continue
            }
            val a = atx.matchEntire(line)
            if (a != null) {
                val text = plain(a.groupValues[2])
                if (text.isNotEmpty()) result += Heading(a.groupValues[1].length, text)
                paragraphStart = true
                i++
                continue
            } else if (i + 1 < lines.size && line.isNotBlank() && !blockStart.containsMatchIn(line) && paragraphStart) {
                val next = lines[i + 1]
                val level = when {
                    setext1.matches(next) -> 1
                    setext2.matches(next) -> 2
                    else -> 0
                }
                if (level > 0) {
                    result += Heading(level, plain(line))
                    paragraphStart = true
                    i += 2
                    continue
                }
            }
            paragraphStart = line.isBlank()
            i++
        }
        return result
    }

    /** Strips inline Markdown so "**Proof** of `x`" becomes "Proof of x". */
    fun plain(text: String): String = text
        .replace(Regex("!\\[([^\\]]*)\\]\\([^)]*\\)"), "$1")
        .replace(Regex("\\[([^\\]]*)\\]\\([^)]*\\)"), "$1")
        .replace(Regex("\\\\[()\\[\\]]"), "")
        .replace(Regex("[*_~`$]"), "")
        .replace(Regex("<[^>]+>"), "")
        .replace(Regex("\\s+"), " ")
        .trim()

    /** First H1, else first heading, else the first line of text; trimmed for use as a file name. */
    fun suggestTitle(markdown: String, fallback: String = "Pasted note"): String {
        val hs = headings(markdown)
        val chosen = hs.firstOrNull { it.level == 1 }?.text ?: hs.firstOrNull()?.text
            ?: markdown.lineSequence().map { plain(it.trimStart('#', '>', '-', '*', ' ')) }.firstOrNull { it.isNotBlank() }
            ?: fallback
        val t = chosen.take(60).trim().trimEnd('.', ':', ',')
        return t.ifBlank { fallback }
    }
}
