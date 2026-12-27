package dev.markforge.feature.latex.engine

import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection

/**
 * TeX packages that aren't in the bundled TeX Live set (acmart, IEEEtran, newtx, …), downloaded
 * from TeX Live when a document needs them and kept on the phone for every later compile.
 *
 * Packages come from TeX Live 2023's final package repository ("tlnet-final"), the same release
 * as the bundled pdfTeX and LaTeX kernel, so they fit together. Only the files pdfTeX can use are
 * kept (tex/, fonts/ without OpenType/TrueType, bibtex/); documentation and sources are skipped.
 * They form one extra TEXMF tree ([treeDir]) that the engine mounts after the bundled ones, so a
 * bundled file always wins over a downloaded one.
 *
 * Which package provides a file ("acmart.cls" -> acmart, "LinLibertineT-tlf-t1.tfm" -> libertine)
 * comes from an index of file names made from TeX Live 2023's final package database. The index
 * ships with the app; without it, the database is downloaded once and reduced to the same index.
 */
class TexPackages(
    val root: File,
    private val http: Http = Http(),
    /** The file index that ships with the app (xz), so looking a file up needs no download. */
    private val shippedIndex: () -> InputStream? = { null },
    /** Names of the files the app's own TeX Live set has: never downloaded. */
    bundledNames: () -> Set<String> = { emptySet() },
) {
    val bundled: Set<String> by lazy(bundledNames)
    val treeDir: File get() = File(root, "texmf-dist")
    private val indexFile get() = File(root, "index-tl2023.tsv")
    private val installedDir get() = File(root, "installed")

    /** Fetches URLs; replaced in tests. */
    open class Http {
        open fun open(url: String): InputStream {
            var target = java.net.URI(url).toURL()
            repeat(6) {
                val conn = target.openConnection() as HttpURLConnection
                conn.connectTimeout = 20_000
                conn.readTimeout = 60_000
                conn.instanceFollowRedirects = false
                conn.setRequestProperty("User-Agent", "MarkForge (offline LaTeX for Android)")
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location") ?: throw IOException("Redirect without a location from $target")
                    conn.disconnect()
                    target = target.toURI().resolve(location.replace(" ", "%20")).toURL()
                    return@repeat
                }
                if (code != 200) {
                    conn.disconnect()
                    throw HttpError(code, target.toString())
                }
                return conn.inputStream
            }
            throw IOException("Too many redirects for $url")
        }
    }

    class HttpError(val code: Int, url: String) : IOException("HTTP $code for $url")

    /** Told how many bytes of what have been downloaded so far (for "Downloading newtx (2.1 MB)"). */
    @Volatile var onDownload: ((what: String, bytes: Long) -> Unit)? = null

    /** Mirrors fastest first, measured once per app run (a mirror far away can be very slow). */
    @Volatile private var mirrorOrder: List<String>? = null

    private fun mirrors(): List<String> {
        mirrorOrder?.let { return it }
        val pool = java.util.concurrent.Executors.newFixedThreadPool(MIRRORS.size)
        val timed = try {
            MIRRORS.map { m ->
                pool.submit<Long?> {
                    runCatching {
                        val start = System.nanoTime()
                        http.open(m + "tlpkg/texlive.tlpdb.sha512").use { it.read(ByteArray(64)) }
                        (System.nanoTime() - start) / 1_000_000
                    }.getOrNull()
                }
            }.map { f -> runCatching { f.get(10, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull() }
        } finally {
            pool.shutdownNow()
        }
        // TeX Live 2023 mirrors that answered, fastest first; then the rest in the default order.
        val answered = MIRRORS.indices.filter { timed[it] != null }.sortedBy { timed[it]!! }.map { MIRRORS[it] }
        val order = answered + MIRRORS.filter { it !in answered }
        // Keep the current-TeX-Live fallback last even if it answers fastest (it doesn't match the engine).
        val last = MIRRORS.last()
        return (order.filter { it != last } + last).also { if (answered.isNotEmpty()) mirrorOrder = it }
    }

    /** Installed packages, by name. */
    fun installed(): List<String> = installedDir.listFiles()?.map { it.name.removeSuffix(".txt") }?.sorted().orEmpty()

    /**
     * The packages the project being compiled uses; null for all. Only these are handed to the
     * engine: it holds them in memory, and everything ever downloaded (hundreds of MB after a few
     * templates) would exhaust a phone's.
     */
    @Volatile var active: Set<String>? = null

    /** Files of the [active] packages, relative to [treeDir] (what the engine mounts). */
    fun files(): List<String> {
        val names = active ?: return allFiles()
        return names.flatMapTo(java.util.TreeSet()) { filesOf(it) }.filter { File(treeDir, it).isFile }
    }

    private fun filesOf(pkg: String): List<String> = File(installedDir, "$pkg.txt").takeIf { it.isFile }?.readLines()?.filter { it.isNotBlank() }.orEmpty()

    private fun allFiles(): List<String> {
        val base = treeDir
        if (!base.isDirectory) return emptyList()
        return base.walkTopDown().filter { it.isFile && !it.name.endsWith(".part") }.map { it.relativeTo(base).invariantSeparatorsPath }.sorted().toList()
    }

    /**
     * Every file of the extra tree as one stream, so the engine reads thousands of small files
     * (a font package has hundreds) with a single request:
     * [4-byte big-endian length of the index][index JSON: [[path, offset, size], …]][file bytes…]
     */
    fun bundleStream(): InputStream {
        val base = treeDir
        val list = files()
        var offset = 0L
        val index = StringBuilder("[")
        val sizes = list.map { File(base, it).length() }
        list.forEachIndexed { i, path ->
            if (i > 0) index.append(',')
            index.append("[\"").append(path.replace("\\", "\\\\").replace("\"", "\\\"")).append("\",").append(offset).append(',').append(sizes[i]).append(']')
            offset += sizes[i]
        }
        index.append(']')
        val json = index.toString().toByteArray(Charsets.UTF_8)
        val header = java.nio.ByteBuffer.allocate(4).putInt(json.size).array() + json
        val parts = sequenceOf<() -> InputStream>({ header.inputStream() }) + list.asSequence().mapIndexed { i, path ->
            {
                // Exactly the indexed size, even if a file changed meanwhile.
                val f = File(base, path)
                val data = if (f.isFile) f.readBytes() else ByteArray(0)
                ByteArray(sizes[i].toInt()).also { data.copyInto(it, 0, 0, minOf(data.size, it.size)) }.inputStream()
            }
        }
        val iterator = parts.iterator()
        return java.io.SequenceInputStream(object : java.util.Enumeration<InputStream> {
            override fun hasMoreElements() = iterator.hasNext()
            override fun nextElement() = iterator.next()()
        })
    }

    /** Changes whenever the set of [active] packages does (lets the engine skip re-sending them). */
    fun version(): String {
        val names = installed().filter { active?.contains(it) ?: true }
        return if (names.isEmpty()) "" else names.joinToString(",").hashCode().toUInt().toString(16) + "-" + names.size
    }

    fun sizeBytes(): Long = if (root.isDirectory) root.walkTopDown().filter { it.isFile }.sumOf { it.length() } else 0L

    /** Removes every downloaded package (the index stays). */
    fun clear() {
        treeDir.deleteRecursively()
        installedDir.deleteRecursively()
    }

    /** The TeX Live package that provides [fileName], or null if TeX Live has no such file. */
    fun packageFor(fileName: String): String? = packagesFor(listOf(fileName))[fileName]

    /** The TeX Live package of each of [fileNames] that TeX Live has. */
    fun packagesFor(fileNames: Collection<String>): Map<String, String> {
        if (fileNames.isEmpty()) return emptyMap()
        ensureIndex()
        val wanted = fileNames.groupBy { it.substringAfterLast('/') }
        val providers = HashMap<String, MutableList<String>>()
        indexFile.bufferedReader().useLines { lines ->
            for (line in lines) {
                val tab = line.indexOf('\t')
                if (tab > 0) line.substring(0, tab).let { if (it in wanted) providers.getOrPut(it) { ArrayList() }.add(line.substring(tab + 1)) }
            }
        }
        val installed = installed().toSet()
        val out = LinkedHashMap<String, String>()
        for ((base, names) in wanted) {
            val candidates = providers[base] ?: continue
            // Several packages can carry a file name: the package called like the file, then one that
            // is already on the phone, then the first.
            val pick = candidates.firstOrNull { it == base.substringBeforeLast('.') } ?: candidates.firstOrNull { it in installed } ?: candidates.first()
            names.forEach { out[it] = pick }
        }
        return out
    }

    private fun ensureIndex() {
        if (indexFile.isFile && indexFile.length() > 0) return
        root.mkdirs()
        val tmp = File(root, ".index.part")
        val shipped = runCatching {
            shippedIndex()?.use { raw -> tmp.outputStream().use { out -> org.tukaani.xz.XZInputStream(raw).copyTo(out) } } != null
        }.getOrDefault(false)
        if (shipped && tmp.length() > 0 && tmp.renameTo(indexFile)) return
        tryMirrors("tlpkg/texlive.tlpdb.xz", "the TeX Live package list") { input ->
            tmp.bufferedWriter().use { out -> buildIndex(org.tukaani.xz.XZInputStream(input).bufferedReader(), out) }
        }
        if (!tmp.renameTo(indexFile)) throw IOException("Couldn't save the TeX Live package index.")
    }

    /**
     * Downloads [pkg] and adds its pdfTeX-usable files to the extra tree. Returns how many files
     * were added. Files the tree already has are kept.
     */
    fun install(pkg: String): Int {
        require(pkg.matches(PACKAGE_NAME)) { "Bad package name: $pkg" }
        val added = ArrayList<String>()
        tryMirrors("archive/$pkg.tar.xz", pkg) { input ->
            added.clear()
            extractRunfiles(org.tukaani.xz.XZInputStream(input), treeDir, added)
        }
        markInstalled(pkg, added)
        return added.size
    }

    /**
     * Installs [pkgs], several at a time (most are small: the wait is the connection, not the size).
     * Returns the ones that failed, with the reason.
     */
    fun installAll(pkgs: Collection<String>, onDone: (pkg: String, done: Int, total: Int) -> Unit = { _, _, _ -> }): Map<String, Exception> {
        if (pkgs.isEmpty()) return emptyMap()
        mirrors() // measured once, before the downloads compete for the connection
        val failed = java.util.concurrent.ConcurrentHashMap<String, Exception>()
        val done = java.util.concurrent.atomic.AtomicInteger()
        val pool = java.util.concurrent.Executors.newFixedThreadPool(minOf(PARALLEL_DOWNLOADS, pkgs.size))
        try {
            pkgs.map { pkg ->
                pool.submit {
                    try {
                        install(pkg)
                    } catch (e: Exception) {
                        failed[pkg] = e
                    }
                    onDone(pkg, done.incrementAndGet(), pkgs.size)
                }
            }.forEach { it.get() }
        } finally {
            pool.shutdownNow()
        }
        return failed
    }

    /**
     * Installs what [sources] (the project's LaTeX files) will ask TeX for and neither the project
     * ([own] file names) nor the app has, and what those packages ask for in turn. Files TeX Live
     * doesn't have are left for TeX to report.
     */
    fun installRequested(sources: Sequence<String>, own: Set<String>, progress: (String) -> Unit): Requested {
        val seen = HashSet<String>()
        val installed = ArrayList<String>()
        val failed = LinkedHashMap<String, Exception>()
        val needed = LinkedHashSet<String>()
        var wanted: Set<String> = sources.flatMapTo(LinkedHashSet()) { TexDependencies.requested(it) }
        while (wanted.isNotEmpty()) {
            val open = wanted.filter { seen.add(it) && it !in own && it !in bundled && it.lowercase() !in XETEX_ONLY }
            if (open.isEmpty()) break
            var tree = byName()
            val missing = packagesFor(open.filter { it !in tree }).values.toCollection(LinkedHashSet())
            val have = installed().toSet()
            val toInstall = missing.filter { it !in have && it !in failed }
            if (toInstall.isNotEmpty()) {
                progress(downloading(toInstall))
                failed += installAll(toInstall) { pkg, done, total -> if (total > 1) progress("Downloaded $pkg ($done of $total packages)") }
                installed += toInstall.filter { it !in failed }
                tree = byName()
            }
            val owners = owners()
            open.forEach { name -> owners[name]?.let { needed += it } }
            wanted = open.mapNotNull { tree[it] }.filter { it.length() < 2_000_000 }
                .flatMapTo(LinkedHashSet()) { TexDependencies.requested(it.readText(Charsets.ISO_8859_1), fromPackage = true) }
        }
        return Requested(needed, installed, failed)
    }

    /** [needed]: every package the project uses; [installed]: those downloaded just now; [failed]: those that couldn't be. */
    class Requested(val needed: Set<String>, val installed: List<String>, val failed: Map<String, Exception>)

    /** File name -> the installed package it came with. */
    fun owners(): Map<String, String> {
        val out = HashMap<String, String>()
        for (pkg in installed()) for (f in filesOf(pkg)) out.putIfAbsent(f.substringAfterLast('/'), pkg)
        return out
    }

    private fun byName(): Map<String, File> = allFiles().associate { it.substringAfterLast('/') to File(treeDir, it) }

    /**
     * Installs [pkg] from the current TeX Live, for packages newer than the 2023 release. False if
     * there is no such package (or no connection).
     */
    fun installNewer(pkg: String): Boolean {
        if (!pkg.matches(PACKAGE_NAME)) return false
        return try {
            val added = ArrayList<String>()
            http.open(MIRRORS.last() + "archive/$pkg.tar.xz").use { extractRunfiles(org.tukaani.xz.XZInputStream(Counting(it, pkg)), treeDir, added) }
            if (added.isNotEmpty()) markInstalled(pkg, added)
            added.isNotEmpty()
        } catch (e: IOException) {
            false
        }
    }

    private fun markInstalled(pkg: String, files: List<String>) {
        installedDir.mkdirs()
        File(installedDir, "$pkg.txt").writeText(files.joinToString("\n"))
    }

    /** Tries each mirror in turn (a mirror can be down or slow); throws the last error if none works. */
    private fun tryMirrors(path: String, what: String, consume: (InputStream) -> Unit) {
        var last: IOException? = null
        for (mirror in mirrors()) {
            try {
                http.open(mirror + path).use { consume(Counting(it, what)) }
                return
            } catch (e: IOException) {
                if (Thread.currentThread().isInterrupted) throw e
                last = e
            }
        }
        throw last ?: IOException("No mirror answered for $path")
    }

    /** Reports download progress about every 256 KB. */
    private inner class Counting(input: InputStream, private val what: String) : java.io.FilterInputStream(input) {
        private var bytes = 0L
        private var reported = 0L

        override fun read(): Int = super.read().also { if (it >= 0) count(1) }

        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) count(it.toLong()) }

        private fun count(n: Long) {
            bytes += n
            if (bytes - reported >= 256 * 1024) {
                reported = bytes
                onDownload?.invoke(what, bytes)
            }
        }
    }

    companion object {
        /** TeX Live 2023 (matches the bundled engine) first; the current TeX Live as a last resort. */
        val MIRRORS = listOf(
            "https://ftp.math.utah.edu/pub/tex/historic/systems/texlive/2023/tlnet-final/",
            "https://ftp.tu-chemnitz.de/pub/tug/historic/systems/texlive/2023/tlnet-final/",
            "https://mirrors.tuna.tsinghua.edu.cn/tex-historic-archive/systems/texlive/2023/tlnet-final/",
            "https://mirror.ctan.org/systems/texlive/tlnet/",
        )

        /** Parts of texmf-dist pdfTeX + BibTeX can use. */
        private val KEEP_PREFIXES = listOf("tex/", "fonts/tfm/", "fonts/type1/", "fonts/vf/", "fonts/enc/", "fonts/map/", "bibtex/bst/", "bibtex/csf/", "bibtex/bib/")
        private val DROP_PREFIXES = listOf("tex/luatex/", "tex/lualatex/", "tex/xetex/", "tex/xelatex/", "tex/context/", "tex/optex/", "fonts/map/dvipdfmx/", "fonts/map/luatex/")
        private val DROP_EXTENSIONS = setOf("lua", "luc", "otf", "ttf", "ttc", "afm", "mf", "dtx", "ins", "py", "pl", "log", "pdf~")

        const val PARALLEL_DOWNLOADS = 4
        private val PACKAGE_NAME = Regex("[A-Za-z0-9._+-]+")

        /** File names in pgf.index.json ([["tex/generic/pgf/pgf.sty", offset, size], …]). */
        fun pgfNames(json: String): Set<String> = Regex("\\[\"([^\"]+)\"").findAll(json).mapTo(HashSet()) { it.groupValues[1].substringAfterLast('/') }

        fun downloading(pkgs: Collection<String>): String =
            if (pkgs.size == 1) "Downloading the ${pkgs.first()} package" else "Downloading ${pkgs.size} packages: ${pkgs.take(4).joinToString()}${if (pkgs.size > 4) ", …" else ""}"

        /** Per package; a font family archive is far below this. */
        const val MAX_PACKAGE_BYTES = 200L * 1024 * 1024

        fun keepRunfile(rel: String): Boolean {
            if (KEEP_PREFIXES.none { rel.startsWith(it) } || DROP_PREFIXES.any { rel.startsWith(it) }) return false
            val name = rel.substringAfterLast('/')
            if (name.startsWith(".") || rel.split('/').any { it == ".." || it.isEmpty() }) return false
            return name.substringAfterLast('.', "").lowercase() !in DROP_EXTENSIONS
        }

        /** Reduces texlive.tlpdb to "file name<TAB>package" lines for the files [keepRunfile] accepts. */
        fun buildIndex(tlpdb: BufferedReader, out: Appendable) {
            var name: String? = null
            var inRunfiles = false
            while (true) {
                val line = tlpdb.readLine() ?: break
                when {
                    line.isEmpty() -> { name = null; inRunfiles = false }
                    line.startsWith("name ") -> {
                        // Architecture-specific binaries ("foo.x86_64-linux") and collections have no TeX files we want.
                        name = line.substring(5).trim().takeIf { !it.contains('.') && !it.startsWith("collection-") && !it.startsWith("scheme-") }
                        inRunfiles = false
                    }
                    line.startsWith("runfiles") -> inRunfiles = true
                    line.startsWith(" ") -> if (inRunfiles && name != null) {
                        // Relocatable packages (almost all) list files as "RELOC/tex/…", others as "texmf-dist/tex/…".
                        val rel = texmfRelative(line.trim().substringBefore(' '))
                        if (rel != null && keepRunfile(rel)) out.append(rel.substringAfterLast('/')).append('\t').append(name).append('\n')
                    }
                    else -> inRunfiles = false
                }
            }
        }

        /** "texmf-dist/tex/x.sty", "RELOC/tex/x.sty" or (inside a relocatable archive) "tex/x.sty" -> "tex/x.sty". */
        fun texmfRelative(path: String): String? {
            val p = path.removePrefix("./")
            return when {
                p.startsWith("texmf-dist/") -> p.removePrefix("texmf-dist/")
                p.startsWith("RELOC/") -> p.removePrefix("RELOC/")
                KEEP_PREFIXES.any { p.startsWith(it) } -> p
                else -> null
            }
        }

        /**
         * Unpacks the runtime files of a TeX Live package archive (a tar stream) into [dest].
         * Relocatable packages are archived relative to texmf-dist ("tex/latex/…"), the others with
         * the "texmf-dist/" prefix.
         */
        fun extractRunfiles(tar: InputStream, dest: File, added: MutableList<String>) {
            var total = 0L
            TarReader.forEach(tar) { path, size, isFile, data ->
                val rel = texmfRelative(path) ?: return@forEach
                if (!isFile || !keepRunfile(rel)) return@forEach
                total += size
                if (total > MAX_PACKAGE_BYTES) throw IOException("Package is larger than ${MAX_PACKAGE_BYTES / (1024 * 1024)} MB")
                val target = File(dest, rel)
                if (!target.canonicalPath.startsWith(dest.canonicalPath + File.separator)) return@forEach
                if (target.exists()) {
                    added += rel // shared with another package
                    return@forEach
                }
                target.parentFile?.mkdirs()
                // Two packages being unpacked at once can hold the same file.
                val tmp = File(target.parentFile, target.name + "." + Thread.currentThread().id + ".part")
                tmp.outputStream().use { data.copyTo(it) }
                if (!tmp.renameTo(target)) {
                    tmp.delete()
                    throw IOException("Couldn't write $rel")
                }
                added += rel
            }
        }

        private val FILE_NOT_FOUND = Regex("[Ff]ile `([^'`\\s]+)' not found")
        private val CANT_FIND = Regex("I can't find file `([^'`\\s]+)'")
        private val TFM = Regex("=([A-Za-z0-9_.+-]+)(?: at [0-9.]+pt| scaled \\d+)? not loadable: Metric \\(TFM\\) file")
        // mktextfm/mktexmf name the font; mktexpk (a bitmap for a font whose metrics exist) is
        // handled by fontFallback.
        /** pdfTeX knows the font's metrics but found no scalable font, and can't make a bitmap here. */
        private val FONT_FILE = Regex("Font ([A-Za-z0-9_.+-]+) at \\d+ not found")
        private val MKTEX = Regex("(?:Running|running) mktex(?:tfm|mf) ([A-Za-z0-9_][A-Za-z0-9_.+-]*)")
        private val TYPE1 = Regex("\\(file ([A-Za-z0-9_.+-]+\\.pf[ab])\\): cannot open Type 1 font")
        private val BST = Regex("I couldn't open style file ([A-Za-z0-9_.+-]+\\.bst)")
        // Classes that check with \IfFileExists and only warn, e.g. acmart: "You do not have the
        // libertine package installed" / "the inconsolata (zi4.sty) package".
        private val NOT_INSTALLED = Regex("You do not\\s+have the ([A-Za-z0-9_-]+)(?:\\s+\\(([A-Za-z0-9_.-]+\\.sty)\\))?\\s+package\\s+installed")
        /** A LaTeX warning's continuation lines start with "(classname)" and spaces. */
        private val CONTINUATION = Regex("\n\\([A-Za-z0-9@_.-]+\\)\\s+")
        private val ENC = Regex("cannot open encoding file for reading[^\\n]*?\\(file ([A-Za-z0-9_.+-]+\\.enc)\\)|\\(file ([A-Za-z0-9_.+-]+\\.enc)\\): cannot open encoding file")

        /**
         * Whether the file TeX was reading at [pos] is one of the TeX distribution's ("(/…") rather
         * than the project's ("(./…"), from the "(file … )" nesting TeX writes to the log.
         */
        fun requestedByDistribution(log: String, pos: Int): Boolean {
            val stack = ArrayList<Boolean>()
            var i = 0
            while (i < pos) {
                val c = log[i]
                if (c == '(') {
                    val rest = log.substring(i + 1, minOf(log.length, i + 3))
                    when {
                        rest.startsWith("./") || rest.startsWith("..") -> stack += false
                        rest.startsWith("/") -> stack += true
                        else -> stack += stack.lastOrNull() ?: false // "(text)" in a message: no file
                    }
                } else if (c == ')' && stack.isNotEmpty()) {
                    stack.removeAt(stack.size - 1)
                }
                i++
            }
            return stack.lastOrNull() == true
        }

        /** Fonts pdfTeX has the metrics of but no glyphs for ("Font t1xtt at 720 not found"). */
        fun fontsWithoutGlyphs(log: String): List<String> =
            FONT_FILE.findAll(log).map { it.groupValues[1] }.filter { !COMPUTER_MODERN_T1.matches(it) }.distinct().toList()

        private val COMPUTER_MODERN_T1 = Regex("(?:ec|tc)[a-z]{2}\\d{4}")

        /** TeX code that lets a failed document compile with the fonts on the phone, or null. */
        const val LATIN_MODERN = "\\RequirePackage{lmodern}"

        const val NO_EXPANSION = "\\PassOptionsToPackage{expansion=false}{microtype}"

        /** microtype asked to stretch a font that has no scalable form here (pdfTeX doesn't say which). */
        fun expansionFailed(log: String): Boolean = log.replace("\r", "").replace("\n", "").contains("auto expansion is only possible with scalable fonts")

        /**
         * pdfTeX can't make bitmap fonts on the phone. T1-encoded Computer Modern
         * (\\usepackage[T1]{fontenc} without lmodern, common in templates) exists only as bitmaps
         * unless the 60 MB cm-super package is installed; Latin Modern, which is built in, is the
         * same design in scalable form. Returns the preamble that switches to it, or null.
         */
        fun fontFallback(log: String): String? {
            val flat = log.replace("\r", "").replace("\n", "")
            val bitmapOnly = flat.contains("auto expansion is only possible with scalable fonts") ||
                Regex("Font (?:ec|tc)[a-z]{2}\\d{4} at \\d+ not found").containsMatchIn(flat) ||
                Regex("mktexpk [^\\n]* (?:ec|tc)[a-z]{2}\\d{4}").containsMatchIn(log)
            val t1ComputerModern = Regex("(?:T1|TS1)/cm(?:r|ss|tt|vtt|fib|fr|dh)/").containsMatchIn(log) ||
                Regex("\\b(?:ec|tc)[a-z]{2}\\d{4}\\b").containsMatchIn(flat)
            return if (bitmapOnly && t1ComputerModern) LATIN_MODERN else null
        }

        /** Packages that exist only for XeLaTeX/LuaLaTeX; downloading them can't help pdfLaTeX. */
        val XETEX_ONLY = setOf("fontspec.sty", "polyglossia.sty", "unicode-math.sty", "xecjk.sty", "xltxtra.sty", "xunicode.sty", "luacode.sty", "luatexbase.sty", "bidi.sty", "xepersian.sty")

        /** Whether the document stopped because it is written for XeLaTeX or LuaLaTeX. */
        fun needsXeOrLuaTeX(log: String): Boolean {
            val flat = log.replace("\r", "").replace("\n", "").replace(Regex("\\([a-zA-Z@]+\\)\\s+"), " ")
            return Regex("(?:requires?|needs?) (?:either )?(?:Xe|Lua)(?:La)?TeX|must (?:be (?:compiled|run|processed|used) with|use) (?:Xe|Lua)(?:La)?TeX|(?:Xe|Lua)(?:La)?TeX is required|only works with (?:Xe|Lua)", RegexOption.IGNORE_CASE).containsMatchIn(flat)
        }

        /** Extensions of files TeX Live provides (not images or bibliographies, which are the user's). */
        private val FETCHABLE = setOf("sty", "cls", "clo", "def", "cfg", "fd", "ltx", "ldf", "ini", "bst", "tfm", "vf", "pfb", "pfa", "enc", "map", "dict", "lbx", "bbx", "cbx", "csf")

        /**
         * Files a failed compile couldn't find, in the order they were missed. TeX wraps log lines
         * at 79 characters, so wrapped lines are joined before matching.
         */
        fun missingFiles(log: String): List<String> {
            val unwrapped = log.replace("\r\n", "\n")
            val joined = unwrapped.lines().fold(StringBuilder()) { sb, l -> sb.append(l).append(if (l.length == 79) "" else "\n") }.toString()
            val found = LinkedHashSet<String>()
            for (text in listOf(joined, unwrapped, joined.replace(CONTINUATION, " "))) {
                FILE_NOT_FOUND.findAll(text).forEach { m ->
                    val name = m.groupValues[1]
                    // A missing .tex is usually the user's own \input; fetch it only when a file of
                    // the TeX distribution asked for it (newtx's \input binhex.tex).
                    if (!name.endsWith(".tex") || name.endsWith(".code.tex") || requestedByDistribution(text, m.range.first)) found += name
                }
                CANT_FIND.findAll(text).forEach { m -> val n = m.groupValues[1]; found += if (n.contains('.')) n else "$n.tex" }
                TFM.findAll(text).forEach { found += it.groupValues[1] + ".tfm" }
                MKTEX.findAll(text).forEach { found += it.groupValues[1].substringBefore('.') + ".tfm" }
                TYPE1.findAll(text).forEach { found += it.groupValues[1] }
                BST.findAll(text).forEach { found += it.groupValues[1] }
                ENC.findAll(text).forEach { m -> found += (m.groupValues[1].ifEmpty { m.groupValues[2] }) }
                NOT_INSTALLED.findAll(text).forEach { m -> found += m.groupValues[2].ifEmpty { m.groupValues[1] + ".sty" } }
            }
            return found.filter { f ->
                val ext = f.substringAfterLast('.', "").lowercase()
                // .tex files reach here only when a distribution file asked for them (see above).
                val texLibrary = f.endsWith(".tex")
                (ext in FETCHABLE || texLibrary) && !f.contains('/') && f.isNotBlank()
            }
        }
    }
}

/** Minimal reader for the ustar/GNU tar streams TeX Live packages come in. */
object TarReader {
    fun forEach(input: InputStream, onEntry: (path: String, size: Long, isFile: Boolean, data: InputStream) -> Unit) {
        val header = ByteArray(512)
        var longName: String? = null
        var paxPath: String? = null
        while (true) {
            if (!readFully(input, header)) return
            if (header.all { it.toInt() == 0 }) return
            val name = cString(header, 0, 100)
            val size = octal(header, 124, 12)
            val type = header[156].toInt().toChar()
            val magic = cString(header, 257, 6)
            val prefix = if (magic.startsWith("ustar")) cString(header, 345, 155) else ""
            val path = longName ?: paxPath ?: if (prefix.isNotEmpty()) "$prefix/$name" else name
            val padded = (size + 511) / 512 * 512
            when (type) {
                'L' -> { longName = String(readBytes(input, size.toInt()), Charsets.UTF_8).trimEnd('\u0000'); skip(input, padded - size); continue }
                'x' -> {
                    val pax = String(readBytes(input, size.toInt()), Charsets.UTF_8)
                    paxPath = Regex("\\d+ path=([^\\n]*)\\n").find(pax)?.groupValues?.get(1)
                    skip(input, padded - size)
                    continue
                }
                'g' -> { skip(input, padded); continue }
            }
            longName = null
            paxPath = null
            val isFile = type == '0' || type == '\u0000'
            val body = Bounded(input, size)
            onEntry(path, size, isFile, body)
            skip(body, body.remaining)
            skip(input, padded - size)
        }
    }

    private class Bounded(private val input: InputStream, var remaining: Long) : InputStream() {
        override fun read(): Int {
            if (remaining <= 0) return -1
            val b = input.read()
            if (b >= 0) remaining--
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0) return -1
            val n = input.read(b, off, minOf(len.toLong(), remaining).toInt())
            if (n > 0) remaining -= n
            return n
        }

        override fun close() = Unit
    }

    private fun readFully(input: InputStream, buf: ByteArray): Boolean {
        var off = 0
        while (off < buf.size) {
            val n = input.read(buf, off, buf.size - off)
            if (n < 0) {
                if (off == 0) return false
                throw IOException("Truncated tar archive")
            }
            off += n
        }
        return true
    }

    private fun readBytes(input: InputStream, n: Int): ByteArray = ByteArray(n).also { if (!readFully(input, it)) throw IOException("Truncated tar archive") }

    private fun skip(input: InputStream, n: Long) {
        var left = n
        val buf = ByteArray(8192)
        while (left > 0) {
            val r = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (r < 0) throw IOException("Truncated tar archive")
            left -= r
        }
    }

    private fun cString(b: ByteArray, off: Int, len: Int): String {
        var end = off
        while (end < off + len && b[end].toInt() != 0) end++
        return String(b, off, end - off, Charsets.UTF_8)
    }

    private fun octal(b: ByteArray, off: Int, len: Int): Long {
        if (b[off].toInt() and 0x80 != 0) {
            // GNU base-256 size for files over 8 GB (never in TeX Live, but don't misread it).
            var v = 0L
            for (i in off + 1 until off + len) v = (v shl 8) or (b[i].toLong() and 0xff)
            return v
        }
        val s = cString(b, off, len).trim()
        return if (s.isEmpty()) 0L else s.toLong(8)
    }
}
