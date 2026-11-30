package dev.markforge.app.di

import dev.markforge.app.AppViewModel
import dev.markforge.app.ui.LibraryViewModel
import dev.markforge.feature.settings.SettingsViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val appModule = module {
    viewModel { AppViewModel(get(), get(), get(), get()) }
    viewModel { LibraryViewModel(get(), get()) }
    viewModel { SettingsViewModel(get()) }
}
