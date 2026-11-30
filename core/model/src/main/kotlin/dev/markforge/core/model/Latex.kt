package dev.markforge.core.model

import kotlinx.serialization.Serializable

@Serializable
data class LatexProject(
    val name: String,
    val mainFile: String = "main.tex",
    val createdAt: Long,
    val updatedAt: Long,
)

@Serializable
enum class LatexFileKind {
    TEX, BIB, STY, CLS, IMAGE, PDF, FOLDER, OTHER;

    companion object {
        fun of(name: String, isDirectory: Boolean = false): LatexFileKind {
            if (isDirectory) return FOLDER
            return when (name.substringAfterLast('.', "").lowercase()) {
                "tex" -> TEX
                "bib" -> BIB
                "sty" -> STY
                "cls" -> CLS
                "png", "jpg", "jpeg", "webp", "eps" -> IMAGE
                "pdf" -> PDF
                else -> OTHER
            }
        }
    }
}

@Serializable
data class LatexFile(
    val relativePath: String,
    val kind: LatexFileKind,
    val sizeBytes: Long,
)

@Serializable
enum class Severity { ERROR, WARNING, INFO }

@Serializable
data class CompileError(
    val severity: Severity,
    val message: String,
    val file: String? = null,
    val line: Int? = null,
)

@Serializable
data class CompileResult(
    val success: Boolean,
    val pdfPath: String?,
    val log: String,
    val diagnostics: List<CompileError>,
    val passes: Int,
    val durationMs: Long,
) {
    val errorCount: Int get() = diagnostics.count { it.severity == Severity.ERROR }
    val warningCount: Int get() = diagnostics.count { it.severity == Severity.WARNING }
}
