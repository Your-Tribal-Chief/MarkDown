package dev.markforge.app.di

import dev.markforge.app.MainViewModel
import dev.markforge.app.ui.screens.DocumentViewModel
import dev.markforge.app.ui.screens.LatexHomeViewModel
import dev.markforge.app.ui.screens.LibraryViewModel
import dev.markforge.app.ui.screens.PasteViewModel
import dev.markforge.app.ui.screens.SettingsViewModel
import dev.markforge.core.data.RecentFilesRepository
import dev.markforge.core.data.db.MarkForgeDatabase
import dev.markforge.core.data.files.FileRepository
import dev.markforge.core.data.latex.LatexProjectRepository
import dev.markforge.core.data.settings.SettingsRepository
import dev.markforge.core.data.theme.CustomThemeRepository
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import java.io.File

val appModule = module {
    single { MarkForgeDatabase.create(androidContext()) }
    single { RecentFilesRepository(get<MarkForgeDatabase>().recentFiles()) }
    single { CustomThemeRepository(get<MarkForgeDatabase>().customThemes()) }
    single { SettingsRepository(androidContext()) }
    single { FileRepository(androidContext()) }
    single { LatexProjectRepository(File(androidContext().filesDir, "latex_projects")) }

    viewModel { MainViewModel(get()) }
    viewModel { LibraryViewModel(get(), get()) }
    viewModel { params -> DocumentViewModel(params.get(), get(), get()) }
    viewModel { PasteViewModel() }
    viewModel { LatexHomeViewModel(get()) }
    viewModel { SettingsViewModel(get()) }
}
