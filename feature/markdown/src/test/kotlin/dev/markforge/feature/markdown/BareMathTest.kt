package dev.markforge.feature.markdown

import dev.markforge.feature.markdown.render.MathNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Math pasted without its $ delimiters (several apps strip them when copying an answer). */
class BareMathTest {
    /** Renders the normalizer output with ⟦tex⟧ in place of each extracted formula. */
    private fun n(s: String): String {
        val r = MathNormalizer.normalize(s)
        return r.markdown.replace(Regex("\uE000(\\d+)\uE001")) { "⟦" + r.math[it.groupValues[1].toInt()].tex + "⟧" }
    }

    @Test fun screenshotBulletWithBanglaAroundBareMath() {
        val src = "* Connectivity (\\kappa, \\kappa', \\delta): Whitney's inequality \\kappa(G) \\le \\kappa'(G) \\le \\delta(G) এর প্রমাণ; " +
            "k-connected গ্রাফে m \\ge \\lceil \\frac{kn}{2} \\rceil প্রমাণ; Minimal edge cut [S, \\overline{S}]-এর subgraph; Harary graph H_{k,n} আঁকা।"
        assertEquals(
            "* Connectivity (⟦\\kappa, \\kappa', \\delta⟧): Whitney's inequality ⟦\\kappa(G) \\le \\kappa'(G) \\le \\delta(G)⟧ এর প্রমাণ; " +
                "k-connected গ্রাফে ⟦m \\ge \\lceil \\frac{kn}{2} \\rceil⟧ প্রমাণ; Minimal edge cut [⟦S, \\overline{S}⟧]-এর subgraph; Harary graph ⟦H_{k,n}⟧ আঁকা।",
            n(src),
        )
    }

    @Test fun sentenceBracketsStayOutsideTheMath() {
        assertEquals(
            "Connected components (⟦n-m \\le c \\le \\dots⟧), Edge bounds (⟦n-k \\le m \\le \\frac{(n-k)(n-k+1)}{2}⟧), Cayley's formula (⟦n^{n-2}⟧).",
            n("Connected components (n-m \\le c \\le \\dots), Edge bounds (n-k \\le m \\le \\frac{(n-k)(n-k+1)}{2}), Cayley's formula (n^{n-2})."),
        )
    }

    @Test fun nestedGroupsAndTrailingWordsAreHandled() {
        assertEquals(
            "Dominating set (⟦\\gamma(G) \\ge \\lceil \\frac{\\text{diam}(G)+1}{3} \\rceil⟧), Recursive ⟦\\gamma(G)⟧, k-factors.",
            n("Dominating set (\\gamma(G) \\ge \\lceil \\frac{\\text{diam}(G)+1}{3} \\rceil), Recursive \\gamma(G), k-factors."),
        )
    }

    @Test fun englishWordsBoundTheMath() {
        assertEquals("Let ⟦\\alpha⟧ be fixed and ⟦x \\in A⟧ for all x.", n("Let \\alpha be fixed and x \\in A for all x."))
        assertEquals("Absolute value ⟦|x - y| \\le \\epsilon⟧ here.", n("Absolute value |x - y| \\le \\epsilon here."))
    }

    @Test fun nonMathBackslashesAndCodeAreUntouched() {
        val src = "Use `\\frac{a}{b}` in code. It costs \$5 and \$10. Path C:\\Users\\me. A \\textbf{bold} word. The set \\{1,2\\}."
        assertEquals(src, n(src))
        assertTrue(MathNormalizer.normalize(src).math.isEmpty())
        val fenced = "```\n\\alpha \\le \\beta\n```"
        assertEquals(fenced, n(fenced))
    }

    @Test fun delimitedMathIsNotDoubleWrapped() {
        assertEquals("Normal ⟦\\alpha \\le \\beta⟧ and ⟦x^2⟧.", n("Normal \$\\alpha \\le \\beta\$ and \\(x^2\\)."))
    }

    @Test fun tablePipesSeparateCells() {
        val out = n("| a | b |\n|---|---|\n| n \\le m | \\frac{1}{2} |")
        assertEquals("| a | b |\n|---|---|\n| ⟦n \\le m⟧ | ⟦\\frac{1}{2}⟧ |", out)
    }

    @Test fun missingBlankLineBeforeTableIsRestored() {
        val out = n("* CO4: সমাধান করা।\n| ফাইল | টপিক |\n|---|---|\n| 2.pdf | x |")
        assertEquals("* CO4: সমাধান করা।\n\n| ফাইল | টপিক |\n|---|---|\n| 2.pdf | x |", out)
        // A table that already has its blank line, or rows of the same table, are left alone.
        val ok = "text\n\n| a |\n|---|\n| 1 |"
        assertEquals(ok, n(ok))
    }

    @Test fun semicolonsSeparateFormulasAndSingleCharScriptsCount() {
        assertEquals(
            "(⟦k=2 \\rightarrow C_n⟧; ⟦k=3 \\rightarrow⟧ Petersen graph, Tetrahedron/⟦K_4, Q_3⟧)",
            n("(k=2 \\rightarrow C_n; k=3 \\rightarrow Petersen graph, Tetrahedron/K_4, Q_3)"),
        )
        assertEquals("Assignment 3-এর ⟦P_n⟧-এর সংখ্যা", n("Assignment 3-এর P_n-এর সংখ্যা"))
        // snake_case and file names are not math
        val plain = "Open my_file_v2.pdf and 2005006_CSE-421 now."
        assertEquals(plain, n(plain))
    }

    @Test fun userDocumentConstructs() {
        assertEquals("Hall (⟦\\vert{}N(S)\\vert{} \\ge \\vert{}S\\vert{}⟧)", n("Hall (\\vert{}N(S)\\vert{} \\ge \\vert{}S\\vert{})"))
        assertEquals("(Assignment ⟦\\rightarrow⟧ Term Final)", n("(Assignment \\rightarrow Term Final)"))
        assertEquals("⟦P_G(k) = P_{G-e}(k) - P_{G/e}(k)⟧ ও tree-এর জন্য ⟦k(k-1)^{n-1}⟧।", n("P_G(k) = P_{G-e}(k) - P_{G/e}(k) ও tree-এর জন্য k(k-1)^{n-1}।"))
    }

    @Test fun fileNamesAreNotMath() {
        val src = "বর্তমান টার্মের সাজেশন (421_X_Y.pdf) এবং notes_v2.md আর x_1 \\le y_1"
        assertEquals("বর্তমান টার্মের সাজেশন (421_X_Y.pdf) এবং notes_v2.md আর ⟦x_1 \\le y_1⟧", n(src))
    }

    @Test fun tableEndsAtFirstLineWithoutPipes() {
        val out = n("| a | b |\n|---|---|\n| 1 | 2 |\n৩. পরের অংশ\nআরও লেখা")
        assertEquals("| a | b |\n|---|---|\n| 1 | 2 |\n\n### ৩. পরের অংশ\nআরও লেখা", out)
    }

    @Test fun banglaNumberedTitlesBecomeHeadings() {
        val out = n("নিচে দেওয়া হলো:\n১. পরীক্ষার কাঠামো ও গাইডলাইন\nস্যারের গাইডলাইন অনুযায়ী:\nক) বড় একটি প্যাটার্ন পর্যবেক্ষণ (Assignment \\rightarrow Term Final)\n২. এটা একটা পুরো বাক্য।")
        assertEquals(
            "নিচে দেওয়া হলো:\n### ১. পরীক্ষার কাঠামো ও গাইডলাইন\nস্যারের গাইডলাইন অনুযায়ী:\n#### ক) বড় একটি প্যাটার্ন পর্যবেক্ষণ (Assignment ⟦\\rightarrow⟧ Term Final)\n২. এটা একটা পুরো বাক্য।",
            out,
        )
    }
}
