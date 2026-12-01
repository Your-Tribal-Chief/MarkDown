package dev.markforge.feature.latex.project

/** Starter templates bundled in assets/templates/<dir>/. All compile with the bundled engine. */
enum class LatexTemplate(val dir: String, val title: String, val description: String, val files: List<String>) {
    ARTICLE("article", "Blank article", "Title, sections and numbered equations.", listOf("main.tex")),
    PAPER("paper", "Academic paper", "Two-column layout with abstract, table and BibTeX references.", listOf("main.tex", "refs.bib")),
    ASSIGNMENT("assignment", "Math assignment", "Problems and proofs with a course header.", listOf("main.tex")),
    BEAMER("beamer", "Beamer slides", "Madrid theme, overlays, a block and a TikZ diagram.", listOf("main.tex")),
    CV("cv", "Resume / CV", "One page with sections for education, experience and skills.", listOf("main.tex"));

    fun assetPaths(): List<Pair<String, String>> = files.map { it to "templates/$dir/$it" }
}
