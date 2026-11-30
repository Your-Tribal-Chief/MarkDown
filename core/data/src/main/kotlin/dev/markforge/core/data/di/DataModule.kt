package dev.markforge.core.data.di

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import dev.markforge.core.data.db.MarkForgeDatabase
import dev.markforge.core.data.repo.BookmarkRepository
import dev.markforge.core.data.repo.CustomThemeRepository
import dev.markforge.core.data.repo.LibraryRepository
import dev.markforge.core.data.repo.PasteInbox
import dev.markforge.core.data.repo.RecentFilesRepository
import dev.markforge.core.data.repo.SafFileRepository
import dev.markforge.core.data.repo.SettingsRepository
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val dataModule = module {
    single { MarkForgeDatabase.build(androidContext()) }
    single { PreferenceDataStoreFactory.create { androidContext().preferencesDataStoreFile("markforge_settings") } }
    single { RecentFilesRepository(get<MarkForgeDatabase>().recentFiles()) }
    single { BookmarkRepository(get<MarkForgeDatabase>().bookmarks()) }
    single { CustomThemeRepository(get<MarkForgeDatabase>().customThemes()) }
    single { SettingsRepository(get()) }
    single { SafFileRepository(androidContext().contentResolver) }
    single { LibraryRepository(androidContext().filesDir) }
    single { PasteInbox() }
}
