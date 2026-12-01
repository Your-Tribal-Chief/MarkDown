package dev.markforge.feature.settings.di

import dev.markforge.feature.settings.SettingsViewModel
import dev.markforge.feature.settings.studio.ThemeStudioViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val settingsModule = module {
    viewModel { SettingsViewModel(get(), get(), get(), androidContext().cacheDir) }
    viewModel { ThemeStudioViewModel(get(), get()) }
}
