package dev.markforge.feature.latex.di

import dev.markforge.feature.latex.engine.TexEngine
import dev.markforge.feature.latex.engine.TexPackages
import dev.markforge.feature.latex.project.LatexProjectStore
import dev.markforge.feature.latex.ui.LatexHomeViewModel
import dev.markforge.feature.latex.ui.LatexProjectViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import java.io.File

val latexModule = module {
    single { LatexProjectStore(File(androidContext().filesDir, "latex_projects")) }
    single {
        val assets = androidContext().assets
        TexPackages(
            File(androidContext().filesDir, "tex_packages"),
            shippedIndex = { assets.open("tex/index-tl2023.tsv.xz") },
            bundledNames = {
                val names = HashSet<String>()
                // The TeX Live data packages (trim_bundle.py) and PGF/TikZ.
                runCatching { assets.open("tex/bundled.txt").bufferedReader().useLines { names += it } }
                runCatching { names += TexPackages.pgfNames(assets.open("tex/pgf.index.json").bufferedReader().use { it.readText() }) }
                names
            },
        )
    }
    single { TexEngine(androidContext(), get()) }
    viewModel { LatexHomeViewModel(get(), androidContext(), get(), get()) }
    viewModel { params -> LatexProjectViewModel(params.get(), get(), get(), androidContext()) }
}
