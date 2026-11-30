package dev.markforge.feature.markdown

import dev.markforge.feature.markdown.render.HeadingExtractor
import dev.markforge.feature.markdown.render.Toc
import dev.markforge.feature.markdown.render.TocEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class TocAndTitleTest {
    @Test fun atxAndSetextHeadingsOutsideCode() {
        val md = """
            # Intro **bold**
            text
            ```
            # not a heading
            ```
            Section Two
            -----------
            ### Deep `code` #
            #hashtag is not a heading
        """.trimIndent()
        assertEquals(
            listOf(
                HeadingExtractor.Heading(1, "Intro bold"),
                HeadingExtractor.Heading(2, "Section Two"),
                HeadingExtractor.Heading(3, "Deep code"),
            ),
            HeadingExtractor.headings(md),
        )
    }

    @Test fun listDashIsNotSetext() {
        assertEquals(emptyList<HeadingExtractor.Heading>(), HeadingExtractor.headings("- item\n---"))
    }

    @Test fun suggestTitle() {
        assertEquals("Fourier series", HeadingExtractor.suggestTitle("## Setup\n# Fourier series\nbody"))
        assertEquals("Setup", HeadingExtractor.suggestTitle("text\n## Setup"))
        assertEquals("Sure! Here is the proof", HeadingExtractor.suggestTitle("\n\nSure! Here is the proof:\n..."))
        assertEquals("Pasted note", HeadingExtractor.suggestTitle("   \n"))
        assertEquals(60, HeadingExtractor.suggestTitle("# " + "x".repeat(100)).length)
        assertEquals("Link text and x^2", HeadingExtractor.suggestTitle("# [Link text](http://a) and \$x^2\$"))
    }

    @Test fun renderInfoParsingIsForgiving() {
        val info = Toc.parseInfo("""{"toc":[{"level":2,"text":"A","id":"h-0"}],"words":12,"math":3,"extra":true}""")
        assertEquals(1, info.toc.size)
        assertEquals(12, info.words)
        assertEquals(0, Toc.parseInfo("not json").toc.size)
    }

    @Test fun layoutIndentsRelativeAndNeverSkipsLevels() {
        val items = Toc.layout(
            listOf(
                TocEntry(2, "A", "h-0"),
                TocEntry(4, "A.1.1", "h-1"),
                TocEntry(3, "A.2", "h-2"),
                TocEntry(2, "B", "h-3"),
                TocEntry(3, " ", "h-4"),
            ),
        )
        assertEquals(listOf(0, 1, 1, 0), items.map { it.depth })
        assertEquals(4, items.size)
    }
}
