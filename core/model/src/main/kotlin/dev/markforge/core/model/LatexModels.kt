package dev.markforge.core.model

data class LatexProject(
    val name: String,
    val rootPath: String,
    val mainFile: String = "main.tex",
    val createdEpochMs: Long = 0L,
)

enum class LatexFileKind(val extensions: Set<String>) {
    TEX(setOf("tex", "ltx")),
    BIB(setOf("bib")),
    STY(setOf("sty")),
    CLS(setOf("cls")),
    IMAGE(setOf("png", "jpg", "jpeg", "webp", "eps")),
    PDF(setOf("pdf")),
    OTHER(emptySet());

    companion object {
        fun of(fileName: String): LatexFileKind {
            val ext = DocumentType.extensionOf(fileName) ?: return OTHER
            return entries.firstOrNull { ext in it.extensions } ?: OTHER
        }
    }
}

data class LatexFile(
    val relativePath: String,
    val kind: LatexFileKind,
    val sizeBytes: Long = 0L,
    val isDirectory: Boolean = false,
)

enum class Severity { ERROR, WARNING, BADBOX }

data class CompileError(
    val message: String,
    val severity: Severity,
    val file: String? = null,
    val line: Int? = null,
    /** A plain-language suggestion for fixing it, when we recognise the problem. */
    val hint: String? = null,
)

data class CompileResult(
    /** There is a PDF. The document can still have [errors]: like on Overleaf, TeX carries on after most of them. */
    val success: Boolean,
    val pdfPath: String?,
    val log: String,
    val diagnostics: List<CompileError>,
    val passes: Int,
    val durationMs: Long,
    /** The user stopped the compile. */
    val stopped: Boolean = false,
    /** TeX ended after one pass because a TeX Live file is missing that may still be downloaded. */
    val partial: Boolean = false,
) {
    val errors: List<CompileError> get() = diagnostics.filter { it.severity == Severity.ERROR }
    val warnings: List<CompileError> get() = diagnostics.filter { it.severity != Severity.ERROR }
}
