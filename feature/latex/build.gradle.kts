import groovy.json.JsonSlurper
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

/*
 * The on-device TeX engine (BusyTeX WebAssembly build of TeX Live 2023 pdfTeX + bibtex8, plus its
 * TeX Live data packages, ~214 MB) is too large for git, so it is fetched at build time from the
 * pinned GitHub release in texbundle.lock.json and verified by SHA-256. The data packages are then
 * trimmed by tools/texbundle/trim_bundle.py (XeTeX/LuaTeX formats, OpenType/AFM fonts, sources and
 * scripts removed: about 300 MB -> 145 MB uncompressed) and packaged into the APK as assets/tex/.
 * Downloads are cached in <root>/.texbundle-cache.
 */
val texBundleOut = layout.buildDirectory.dir("generated/texbundle/assets")
val texBundleCache = rootProject.layout.projectDirectory.dir(".texbundle-cache")
val fetchTexBundle by tasks.registering {
    val lockFile = file("texbundle.lock.json")
    inputs.file(lockFile)
    inputs.file(rootProject.file("tools/texbundle/trim_bundle.py"))
    outputs.dir(texBundleOut)
    doLast {
        @Suppress("UNCHECKED_CAST")
        val files = (JsonSlurper().parse(lockFile) as Map<String, Any>)["files"] as List<Map<String, Any>>
        val cacheDir = texBundleCache.asFile.apply { mkdirs() }
        val outDir = texBundleOut.get().dir("tex").asFile.apply { mkdirs() }
        fun sha256(f: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            f.inputStream().use { input ->
                val buf = ByteArray(1 shl 20)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
        files.forEach { entry ->
            val name = entry["name"] as String
            val expected = entry["sha256"] as String
            val cached = File(cacheDir, name)
            if (!cached.exists() || sha256(cached) != expected) {
                logger.lifecycle("Downloading TeX bundle file $name")
                var attempt = 0
                while (true) {
                    attempt++
                    try {
                        var url = URI(entry["url"] as String).toURL()
                        var conn = url.openConnection() as HttpURLConnection
                        // GitHub redirects release downloads to its CDN.
                        repeat(5) {
                            conn.instanceFollowRedirects = true
                            conn.connectTimeout = 30_000
                            conn.readTimeout = 120_000
                            if (conn.responseCode in 300..399) {
                                url = URI(conn.getHeaderField("Location")).toURL()
                                conn.disconnect()
                                conn = url.openConnection() as HttpURLConnection
                            }
                        }
                        val tmp = File(cacheDir, "$name.part")
                        conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it, 1 shl 20) } }
                        if (sha256(tmp) != expected) error("checksum mismatch for $name")
                        tmp.renameTo(cached)
                        break
                    } catch (e: Exception) {
                        if (attempt >= 4) throw GradleException("Could not download $name: ${e.message}", e)
                        logger.warn("Retrying $name after: ${e.message}")
                        Thread.sleep(3_000L * attempt)
                    }
                }
            }
        }
        // The engine and its JS glue are shipped as downloaded (the .wasm is Brotli-compressed below).
        File(outDir, "busytex.wasm.br").delete()
        listOf("busytex.wasm", "busytex.js", "busytex_pipeline.js").forEach { File(cacheDir, it).copyTo(File(outDir, it), overwrite = true) }
        // The TeX Live data packages are trimmed to what pdfLaTeX + BibTeX can use (see the script).
        val packages = files.map { it["name"] as String }.filter { it.endsWith(".data") }.map { it.removeSuffix(".data") }
        val script = rootProject.file("tools/texbundle/trim_bundle.py")
        val process = ProcessBuilder(listOf("python3", script.absolutePath, "--brotli", cacheDir.absolutePath, outDir.absolutePath) + packages)
            .redirectErrorStream(true)
            .start()
        val report = process.inputStream.bufferedReader().readText()
        if (process.waitFor() != 0) throw GradleException("Trimming the TeX bundle failed (needs python3; pip install lz4 brotli):\n$report")
        logger.lifecycle(report)
    }
}

android {
    namespace = "dev.markforge.feature.latex"
    compileSdk = 35
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
    sourceSets["main"].assets.srcDir(texBundleOut)
}

tasks.named("preBuild") { dependsOn(fetchTexBundle) }

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

tasks.withType<Test>().configureEach {
    // Lets the real-compile smoke test find the engine and fixtures.
    systemProperty("markforge.texbundle", texBundleOut.get().dir("tex").asFile.absolutePath)
    systemProperty("markforge.root", rootProject.projectDir.absolutePath)
    environment("MF_TEX_SMOKE", System.getenv("MF_TEX_SMOKE") ?: "")
    environment("MF_NET_TEST", System.getenv("MF_NET_TEST") ?: "")
}

dependencies {
    implementation(project(":core:designsystem"))
    implementation(project(":core:data"))
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.documentfile)
    implementation(libs.brotli.dec)
    implementation(libs.xz)
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation("org.apache.commons:commons-compress:1.26.1")
    testImplementation(libs.kotlinx.coroutines.test)
}
