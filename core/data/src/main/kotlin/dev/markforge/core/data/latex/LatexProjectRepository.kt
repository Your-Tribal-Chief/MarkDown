package dev.markforge.core.data.latex

import dev.markforge.core.model.FileNames
import dev.markforge.core.model.LatexFile
import dev.markforge.core.model.LatexFileKind
import dev.markforge.core.model.LatexProject
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Plain-filesystem store for LaTeX projects under `filesDir/latex_projects/`.
 * Every path is checked so nothing can be read or written outside a project.
 */
class LatexProjectRepository(private val root: File) {

    init { root.mkdirs() }

    fun list(): List<LatexProject> = root.listFiles { f -> f.isDirectory }.orEmpty()
        .map { dir ->
            LatexProject(
                name = dir.name,
                mainFile = detectMainFile(dir),
                createdAt = dir.lastModified(),
                updatedAt = dir.walkTopDown().maxOfOrNull { it.lastModified() } ?: dir.lastModified(),
            )
        }
        .sortedByDescending { it.updatedAt }

    fun projectDir(name: String): File {
        val safe = FileNames.sanitize(name)
        return File(root, safe).also { requireInside(root, it) }
    }

    fun create(name: String, template: LatexTemplate = LatexTemplate.BLANK_ARTICLE): LatexProject {
        val safe = uniqueName(FileNames.sanitize(name, fallback = "project"))
        val dir = File(root, safe)
        if (!dir.mkdirs()) throw IOException("Couldn't create project folder \"$safe\".")
        File(dir, IMAGES_DIR).mkdirs()
        File(dir, MAIN_FILE).writeText(template.mainTex(safe))
        val now = System.currentTimeMillis()
        return LatexProject(name = safe, mainFile = MAIN_FILE, createdAt = now, updatedAt = now)
    }

    fun rename(from: String, to: String): LatexProject {
        val src = projectDir(from)
        if (!src.isDirectory) throw IOException("Project \"$from\" doesn't exist.")
        val target = FileNames.sanitize(to, fallback = from)
        if (target == src.name) return list().first { it.name == target }
        val dst = File(root, uniqueName(target))
        if (!src.renameTo(dst)) throw IOException("Couldn't rename project to \"$target\".")
        return list().first { it.name == dst.name }
    }

    fun delete(name: String): Boolean = projectDir(name).let { it.isDirectory && it.deleteRecursively() }

    fun files(project: String): List<LatexFile> {
        val dir = projectDir(project)
        return dir.walkTopDown().filter { it != dir }
            .map { f ->
                LatexFile(
                    relativePath = f.relativeTo(dir).invariantSeparatorsPath,
                    kind = LatexFileKind.of(f.name, f.isDirectory),
                    sizeBytes = if (f.isFile) f.length() else 0,
                )
            }
            .sortedWith(compareBy<LatexFile>({ it.relativePath.count { c -> c == '/' } }, { it.relativePath.lowercase() }))
            .toList()
    }

    fun resolve(project: String, relativePath: String): File {
        val rel = FileNames.safeRelativePath(relativePath)
            ?: throw IOException("\"$relativePath\" isn't a valid path inside the project.")
        val dir = projectDir(project)
        return File(dir, rel).also { requireInside(dir, it) }
    }

    fun readFile(project: String, relativePath: String): String = resolve(project, relativePath).readText()

    fun writeFile(project: String, relativePath: String, content: String) {
        val f = resolve(project, relativePath)
        f.parentFile?.mkdirs()
        f.writeText(content)
    }

    fun createFile(project: String, relativePath: String, content: String = ""): LatexFile {
        val f = resolve(project, relativePath)
        if (f.exists()) throw IOException("\"${f.name}\" already exists.")
        f.parentFile?.mkdirs()
        f.writeText(content)
        return LatexFile(f.relativeTo(projectDir(project)).invariantSeparatorsPath, LatexFileKind.of(f.name), f.length())
    }

    fun createFolder(project: String, relativePath: String) {
        val f = resolve(project, relativePath)
        if (!f.mkdirs() && !f.isDirectory) throw IOException("Couldn't create folder \"$relativePath\".")
    }

    fun renameFile(project: String, from: String, to: String) {
        val src = resolve(project, from)
        val dst = resolve(project, to)
        if (dst.exists()) throw IOException("\"${dst.name}\" already exists.")
        dst.parentFile?.mkdirs()
        if (!src.renameTo(dst)) throw IOException("Couldn't rename \"$from\".")
    }

    fun deleteFile(project: String, relativePath: String): Boolean =
        resolve(project, relativePath).deleteRecursively()

    /**
     * Copies an image into `images/` and returns the path to use in
     * `\includegraphics`, relative to the project root.
     */
    fun importImage(project: String, fileName: String, input: InputStream): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext !in IMAGE_EXTENSIONS) throw IOException("Unsupported image type \".$ext\". Use PNG, JPG, PDF, or WEBP.")
        val base = FileNames.sanitize(fileName.substringBeforeLast('.'), fallback = "image").replace(' ', '_')
        val dir = resolve(project, IMAGES_DIR).apply { mkdirs() }
        var candidate = File(dir, "$base.$ext")
        var i = 2
        while (candidate.exists()) candidate = File(dir, "${base}_${i++}.$ext")
        candidate.outputStream().use { out -> input.copyTo(out) }
        return "$IMAGES_DIR/${candidate.name}"
    }

    private fun detectMainFile(dir: File): String {
        if (File(dir, MAIN_FILE).isFile) return MAIN_FILE
        return dir.listFiles { f -> f.isFile && f.extension == "tex" }.orEmpty()
            .firstOrNull { runCatching { it.readText().contains("\\documentclass") }.getOrDefault(false) }
            ?.name ?: MAIN_FILE
    }

    private fun uniqueName(base: String): String {
        if (!File(root, base).exists()) return base
        var i = 2
        while (File(root, "$base ($i)").exists()) i++
        return "$base ($i)"
    }

    private fun requireInside(parent: File, child: File) {
        val p = parent.canonicalFile
        val c = child.canonicalFile
        if (c != p && !c.path.startsWith(p.path + File.separator)) {
            throw IOException("Path escapes the project folder.")
        }
    }

    companion object {
        const val MAIN_FILE = "main.tex"
        const val IMAGES_DIR = "images"
        val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "pdf", "webp")

        /** The snippet the editor inserts after an image import. */
        fun includeGraphics(path: String, width: String = "0.8\\linewidth"): String =
            "\\begin{figure}[h]\n  \\centering\n  \\includegraphics[width=$width]{$path}\n  \\caption{}\n\\end{figure}"
    }
}
