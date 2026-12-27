package dev.markforge.feature.latex.project

import dev.markforge.core.data.util.PathSanitizer
import dev.markforge.core.model.LatexFile
import dev.markforge.core.model.LatexFileKind
import dev.markforge.core.model.LatexProject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * LaTeX projects on disk: each project is a folder in filesDir/latex_projects/<name>/.
 * Every path coming from the UI is resolved inside the project root, so "../" can't escape.
 */
class LatexProjectStore(val root: File) {

    companion object {
        val EDITABLE_EXTENSIONS = setOf("tex", "bib", "sty", "cls", "bst", "txt", "def", "cfg")
        val IMPORTABLE_IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "pdf", "webp")
        /**
         * Files TeX regenerates on every build. Not .bbl: the app never saves one, so it came with the
         * project (arXiv sources) and can be its only bibliography.
         */
        val BUILD_EXTENSIONS = setOf("aux", "log", "toc", "out", "blg", "nav", "snm", "lof", "lot", "fls", "fdb_latexmk", "synctex", "vrb", "xdv")
        private const val MAIN_MARKER = ".markforge-main"
        private val DOCUMENT_CLASS = Regex("\\\\documentclass\\s*(?:\\[[^\\]]*\\])?\\s*\\{([^}]*)\\}")
        private val INPUTS = Regex("\\\\(?:input|include|subfile|import)\\s*\\{")
        /** Documents that are normally a part of another one. */
        private val PART_CLASSES = setOf("standalone", "subfiles")
        private val MAIN_NAMES = listOf("main", "thesis", "paper", "report", "template", "book", "dissertation", "article", "manuscript", "root")
        private val SIDE_NAMES = listOf("test", "figure", "fig_", "cover", "letter", "poster", "response", "rebuttal", "supp")
    }

    fun list(): List<LatexProject> =
        root.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }
            ?.sortedByDescending { lastTouched(it) }
            ?.map { LatexProject(it.name, it.absolutePath, mainFile(it), it.lastModified()) }
            .orEmpty()

    fun get(name: String): LatexProject? = projectDir(name)?.takeIf { it.isDirectory }?.let {
        LatexProject(it.name, it.absolutePath, mainFile(it), it.lastModified())
    }

    fun projectDir(name: String): File? = PathSanitizer.resolveInside(root, PathSanitizer.sanitizeFileName(name))?.takeIf { it != root.canonicalFile }

    /** Creates a project from template files (relative path -> bytes) and returns it. */
    fun create(name: String, files: Map<String, ByteArray>): LatexProject {
        root.mkdirs()
        val dir = PathSanitizer.uniqueFile(root, PathSanitizer.sanitizeFileName(name, "Untitled project"))
        if (!dir.mkdirs()) throw IOException("Couldn't create the project folder.")
        File(dir, "images").mkdirs()
        files.forEach { (rel, bytes) ->
            val target = PathSanitizer.resolveInside(dir, rel) ?: throw IOException("Bad template path: $rel")
            target.parentFile?.mkdirs()
            target.writeBytes(bytes)
        }
        return get(dir.name)!!
    }

    /** Creates a project from a picked folder (its contents become the project). */
    fun importProject(name: String, source: ImportNode): Pair<LatexProject, ImportStats> {
        root.mkdirs()
        val dir = PathSanitizer.uniqueFile(root, PathSanitizer.sanitizeFileName(name, "Imported project"))
        val stats = try {
            FolderImporter.copyContents(source, dir)
        } catch (e: Exception) {
            dir.deleteRecursively()
            throw e
        }
        if (stats.files == 0) {
            dir.deleteRecursively()
            throw IOException("That folder has no files MarkForge can import.")
        }
        return get(dir.name)!! to stats
    }

    /**
     * Creates a project from a .zip, like Overleaf's "Upload Project". A zip that holds a single
     * folder (zipped on a computer, or a GitHub archive) gives that folder's contents.
     */
    fun importZipProject(name: String, open: () -> InputStream): Pair<LatexProject, ImportStats> {
        root.mkdirs()
        val staging = File(root, ".import-${System.nanoTime()}")
        try {
            val stats = ZipImporter.extract(open, staging)
            if (stats.files == 0) {
                throw IOException("That .zip has no files MarkForge can import." + if (stats.skipped.isNotEmpty()) " Skipped: " + stats.skipped.take(3).joinToString() else "")
            }
            val content = ZipImporter.singleTopFolder(staging) ?: staging
            val dir = PathSanitizer.uniqueFile(root, PathSanitizer.sanitizeFileName(name, "Imported project"))
            if (!content.renameTo(dir)) {
                // Different storage volume (shouldn't happen inside filesDir): copy instead.
                content.copyRecursively(dir)
            }
            return get(dir.name)!! to stats
        } finally {
            staging.deleteRecursively()
        }
    }

    /** Unpacks a .zip into [folder] of the project ("" = root). Files that already exist are kept. */
    fun importZipInto(project: LatexProject, folder: String, open: () -> InputStream): ImportStats {
        val stats = ZipImporter.extract(open, folderDir(project, folder))
        if (stats.files == 0 && stats.folders == 0) throw IOException("Nothing in that .zip could be added." + if (stats.skipped.isNotEmpty()) " Skipped: " + stats.skipped.take(3).joinToString() else "")
        return stats
    }

    /** Copies a picked folder into [folder] of the project (e.g. "" for the root, "sections"). */
    fun importFolder(project: LatexProject, folder: String, source: ImportNode): Pair<String, ImportStats> {
        val parent = folderDir(project, folder)
        val (dir, stats) = FolderImporter.copyAsSubfolder(source, parent)
        return dir.relativeTo(dirOf(project)).invariantSeparatorsPath to stats
    }

    /** The project folder [folder] ("" = project root), created if needed; never outside the project. */
    fun folderDir(project: LatexProject, folder: String): File {
        val clean = folder.trim('/').trim()
        if (clean.split('/').any { it == ".." }) throw IOException("That folder is outside the project.")
        val dir = if (clean.isEmpty() || clean == ".") dirOf(project) else file(project, cleanRelative(clean))
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Couldn't create $folder")
        return dir
    }

    fun rename(project: LatexProject, newName: String): LatexProject {
        val from = File(project.rootPath)
        val clean = PathSanitizer.sanitizeFileName(newName, project.name)
        if (clean == from.name) return project
        val to = PathSanitizer.uniqueFile(root, clean)
        if (!from.renameTo(to)) throw IOException("Couldn't rename the project.")
        return get(to.name)!!
    }

    fun delete(project: LatexProject): Boolean = dirOf(project).deleteRecursively()

    /**
     * All files and folders as paths relative to the project root, in tree order: each folder is
     * followed by its own contents (folders first, then files, by name), so a list shows them
     * nested under the folder they belong to.
     */
    fun tree(project: LatexProject): List<LatexFile> {
        val base = dirOf(project)
        val out = ArrayList<LatexFile>()
        fun visit(dir: File, depth: Int) {
            if (depth > 32) return
            val children = dir.listFiles()?.filter { !it.name.startsWith(".") }.orEmpty()
                .sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }, { it.name }))
            for (f in children) {
                val rel = f.relativeTo(base).invariantSeparatorsPath
                out += LatexFile(rel, if (f.isDirectory) LatexFileKind.OTHER else LatexFileKind.of(f.name), if (f.isFile) f.length() else 0L, f.isDirectory)
                if (f.isDirectory) visit(f, depth + 1)
            }
        }
        visit(base, 0)
        return out
    }

    fun file(project: LatexProject, rel: String): File =
        PathSanitizer.resolveInside(dirOf(project), rel) ?: throw IOException("That path is outside the project.")

    fun createFile(project: LatexProject, rel: String, content: String = ""): String {
        var cleanRel = cleanRelative(rel)
        // "chapter1" means chapter1.tex.
        if (!cleanRel.substringAfterLast('/').contains('.')) cleanRel += ".tex"
        val ext = cleanRel.substringAfterLast('.', "").lowercase()
        require(ext in EDITABLE_EXTENSIONS) { "Use one of: ${EDITABLE_EXTENSIONS.sorted().joinToString { ".$it" }}" }
        val target = file(project, cleanRel)
        if (target.exists()) throw IOException("${target.name} already exists.")
        target.parentFile?.mkdirs()
        target.writeText(content)
        return cleanRel
    }

    fun createFolder(project: LatexProject, rel: String): String {
        val cleanRel = cleanRelative(rel)
        file(project, cleanRel).mkdirs()
        return cleanRel
    }

    fun renameFile(project: LatexProject, from: String, toName: String): String {
        val src = file(project, from)
        val newName = PathSanitizer.sanitizeFileName(toName)
        val dst = File(src.parentFile, newName)
        if (PathSanitizer.resolveInside(dirOf(project), dst.relativeTo(dirOf(project)).path) == null) throw IOException("Bad name.")
        if (dst.exists()) throw IOException("$newName already exists.")
        if (!src.renameTo(dst)) throw IOException("Couldn't rename ${src.name}.")
        if (readMainMarker(project) == from) setMainFile(project, dst.relativeTo(dirOf(project)).invariantSeparatorsPath)
        return dst.relativeTo(dirOf(project)).invariantSeparatorsPath
    }

    fun deleteFile(project: LatexProject, rel: String): Boolean {
        val f = file(project, rel)
        if (f == dirOf(project).canonicalFile) return false
        return f.deleteRecursively()
    }

    fun read(project: LatexProject, rel: String): String = file(project, rel).readText()

    /** Atomic save: write a sibling temp file, then rename over the original. */
    fun write(project: LatexProject, rel: String, text: String) {
        val target = file(project, rel)
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, ".${target.name}.saving")
        tmp.writeText(text)
        if (!tmp.renameTo(target)) {
            target.writeText(text)
            tmp.delete()
        }
    }

    /** Copies an imported file into [folder] (e.g. "images"), never overwriting; returns its relative path. */
    fun importFile(project: LatexProject, folder: String, fileName: String, bytes: ByteArray): String {
        val dir = folderDir(project, folder)
        val target = PathSanitizer.uniqueFile(dir, PathSanitizer.sanitizeFileName(fileName, "file"))
        target.writeBytes(bytes)
        return target.relativeTo(dirOf(project)).invariantSeparatorsPath
    }

    fun setMainFile(project: LatexProject, rel: String) {
        File(dirOf(project), MAIN_MARKER).writeText(rel)
    }

    /**
     * The file to compile: the one the user picked, else main.tex, else the .tex that looks most like
     * the whole document ([mainScore]). Projects often hold several complete .tex files (figures as
     * standalone documents, tests, a poster), so the first \documentclass isn't enough.
     */
    fun mainFile(dir: File): String {
        File(dir, MAIN_MARKER).takeIf { it.isFile }?.readText()?.trim()?.let { chosen ->
            if (PathSanitizer.resolveInside(dir, chosen)?.isFile == true) return chosen
        }
        if (File(dir, "main.tex").isFile) return "main.tex"
        val texFiles = dir.walkTopDown().onEnter { it == dir || !it.name.startsWith(".") }.filter { it.isFile && it.extension.lowercase() == "tex" }
            .sortedWith(compareBy({ it.relativeTo(dir).invariantSeparatorsPath.count { c -> c == '/' } }, { it.path })).toList()
        return texFiles.mapNotNull { f -> mainScore(f, f.relativeTo(dir).invariantSeparatorsPath)?.let { f to it } }
            .maxByOrNull { it.second }?.first // the first (highest folder, then by name) of equals
            ?.relativeTo(dir)?.invariantSeparatorsPath
            ?: texFiles.firstOrNull()?.relativeTo(dir)?.invariantSeparatorsPath
            ?: "main.tex"
    }

    /** How much [file] looks like the project's main file; null if it isn't a complete document. */
    private fun mainScore(file: File, rel: String): Int? {
        if (file.length() > 4_000_000) return null
        val text = runCatching { file.readText(Charsets.ISO_8859_1) }.getOrNull() ?: return null
        val code = text.lineSequence().filterNot { it.trimStart().startsWith("%") }.joinToString("\n")
        val cls = DOCUMENT_CLASS.find(code)?.groupValues?.get(1)?.trim() ?: return null
        val name = rel.substringAfterLast('/').substringBeforeLast('.').lowercase()
        var score = 0
        if (code.contains("\\begin{document}")) score += 40
        // Chapters and sections pulled in: this is the file that holds the document together.
        score += minOf(INPUTS.findAll(code).count(), 10) * 6
        if (code.contains("\\tableofcontents") || code.contains("\\maketitle")) score += 10
        if (cls in PART_CLASSES) score -= 60
        if (MAIN_NAMES.any { name == it }) score += 30 else if (MAIN_NAMES.any { it in name }) score += 10
        if (SIDE_NAMES.any { it in name }) score -= 25
        return score - 15 * rel.count { it == '/' }
    }

    fun outputPdf(project: LatexProject): File = File(dirOf(project), project.mainFile.substringBeforeLast('.') + ".pdf")

    /** Removes TeX's intermediate files. Returns how many were deleted. */
    fun cleanBuildFiles(project: LatexProject): Int =
        dirOf(project).walkTopDown().filter { it.isFile && it.extension.lowercase() in BUILD_EXTENSIONS }.count { it.delete() }

    /** Zips the project (without build files) into [out]. */
    fun exportZip(project: LatexProject, out: java.io.OutputStream) {
        val base = dirOf(project)
        ZipOutputStream(out).use { zip ->
            base.walkTopDown().filter { it.isFile && !it.name.startsWith(".") && it.extension.lowercase() !in BUILD_EXTENSIONS }.forEach { f ->
                zip.putNextEntry(ZipEntry(project.name + "/" + f.relativeTo(base).invariantSeparatorsPath))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    private fun readMainMarker(project: LatexProject): String? = File(dirOf(project), MAIN_MARKER).takeIf { it.isFile }?.readText()?.trim()

    private fun dirOf(project: LatexProject) = File(project.rootPath).canonicalFile

    private fun lastTouched(dir: File): Long = dir.walkTopDown().maxOfOrNull { it.lastModified() } ?: dir.lastModified()

    private fun cleanRelative(rel: String): String {
        val parts = rel.replace('\\', '/').split('/').filter { it.isNotBlank() && it != "." }
        require(parts.isNotEmpty() && parts.none { it == ".." }) { "Enter a file name." }
        return parts.joinToString("/") { PathSanitizer.sanitizeFileName(it) }
    }
}

/** \includegraphics path for [imageRel] as seen from the main file's folder. */
object GraphicsPath {
    fun relativeTo(mainFile: String, imageRel: String): String {
        val mainDir = mainFile.substringBeforeLast('/', "").split('/').filter { it.isNotEmpty() }
        val img = imageRel.split('/').filter { it.isNotEmpty() }
        var common = 0
        while (common < mainDir.size && common < img.size - 1 && mainDir[common] == img[common]) common++
        val ups = List(mainDir.size - common) { ".." }
        return (ups + img.drop(common)).joinToString("/")
    }

    fun includeCommand(mainFile: String, imageRel: String): String =
        "\\includegraphics[width=0.8\\linewidth]{${relativeTo(mainFile, imageRel)}}"
}
