package dev.markforge.feature.latex.di

import dev.markforge.feature.latex.engine.TexEngine
import dev.markforge.feature.latex.project.LatexProjectStore
import dev.markforge.feature.latex.ui.LatexHomeViewModel
import dev.markforge.feature.latex.ui.LatexProjectViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import java.io.File

val latexModule = module {
    single { LatexProjectStore(File(androidContext().filesDir, "latex_projects")) }
    single { TexEngine(androidContext()) }
    viewModel { LatexHomeViewModel(get(), androidContext()) }
    viewModel { params -> LatexProjectViewModel(params.get(), get(), get(), androidContext()) }
}
