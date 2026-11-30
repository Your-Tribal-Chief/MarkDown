package dev.markforge.core.data.latex

/** Starter documents for new LaTeX projects. */
enum class LatexTemplate(val title: String) {
    BLANK_ARTICLE("Blank article"),
    ACADEMIC_PAPER("Academic paper (two-column)"),
    MATH_ASSIGNMENT("Math assignment"),
    BEAMER("Beamer presentation"),
    RESUME("Resume / CV");

    fun mainTex(projectName: String): String = when (this) {
        BLANK_ARTICLE -> """
            \documentclass[11pt]{article}
            \usepackage[margin=1in]{geometry}
            \usepackage{amsmath,amssymb}
            \usepackage{graphicx}
            \usepackage{hyperref}

            \title{$projectName}
            \author{}
            \date{\today}

            \begin{document}
            \maketitle

            \section{Introduction}
            Write here. Inline math: ${'$'}e^{i\pi} + 1 = 0${'$'}.

            \end{document}
        """.trimIndent()
        ACADEMIC_PAPER -> """
            \documentclass[10pt,twocolumn]{article}
            \usepackage[margin=0.75in]{geometry}
            \usepackage{amsmath,amssymb}
            \usepackage{graphicx}
            \usepackage{booktabs}
            \usepackage{hyperref}

            \title{$projectName}
            \author{Author Name\\ Affiliation}
            \date{}

            \begin{document}
            \maketitle

            \begin{abstract}
            One paragraph summarising the problem, method, and result.
            \end{abstract}

            \section{Introduction}\label{sec:intro}
            See Section~\ref{sec:method}.

            \section{Method}\label{sec:method}
            \begin{equation}
              \mathcal{L}(\theta) = -\sum_{i=1}^{n} \log p_\theta(y_i \mid x_i)
            \end{equation}

            \section{Results}
            \begin{table}[h]
              \centering
              \begin{tabular}{lcc}
                \toprule
                Model & Accuracy & F1 \\
                \midrule
                Baseline & 0.81 & 0.79 \\
                Ours & 0.87 & 0.85 \\
                \bottomrule
              \end{tabular}
              \caption{Example results.}
            \end{table}

            \end{document}
        """.trimIndent()
        MATH_ASSIGNMENT -> """
            \documentclass[12pt]{article}
            \usepackage[margin=1in]{geometry}
            \usepackage{amsmath,amssymb,amsthm}
            \usepackage{enumitem}

            \newtheorem*{solution}{Solution}

            \title{$projectName}
            \author{Name \quad ID}
            \date{\today}

            \begin{document}
            \maketitle

            \section*{Problem 1}
            Evaluate ${'$'}\displaystyle\int_0^1 x^2\,dx${'$'}.

            \begin{solution}
            \begin{align}
              \int_0^1 x^2\,dx &= \left[\frac{x^3}{3}\right]_0^1 \\
                               &= \frac{1}{3}.
            \end{align}
            \end{solution}

            \end{document}
        """.trimIndent()
        BEAMER -> """
            \documentclass{beamer}
            \usetheme{default}
            \title{$projectName}
            \author{Presenter}
            \date{\today}

            \begin{document}
            \frame{\titlepage}

            \begin{frame}{Outline}
              \begin{itemize}
                \item Motivation
                \item Approach
                \item Results
              \end{itemize}
            \end{frame}

            \end{document}
        """.trimIndent()
        RESUME -> """
            \documentclass[11pt]{article}
            \usepackage[margin=0.7in]{geometry}
            \usepackage{enumitem}
            \usepackage{hyperref}
            \pagestyle{empty}
            \setlist{nosep}

            \begin{document}
            \begin{center}
              {\LARGE\bfseries Your Name}\\[2pt]
              email@example.com \;|\; +880 1XXX-XXXXXX \;|\; github.com/you
            \end{center}

            \section*{Education}
            \textbf{University} \hfill 2022 -- 2026\\
            B.Sc. in Computer Science and Engineering

            \section*{Projects}
            \begin{itemize}
              \item \textbf{Project name} -- one line on what it does and your role.
            \end{itemize}

            \section*{Skills}
            Kotlin, Python, C++, Android, Git

            \end{document}
        """.trimIndent()
    }
}
