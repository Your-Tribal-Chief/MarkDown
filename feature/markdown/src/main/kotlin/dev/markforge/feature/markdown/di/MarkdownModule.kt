package dev.markforge.feature.markdown.di

import dev.markforge.feature.markdown.paste.PasteDraftStore
import dev.markforge.feature.markdown.paste.PasteSession
import dev.markforge.feature.markdown.reader.ReaderViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val markdownModule = module {
    single { PasteDraftStore(androidContext().cacheDir) }
    single { PasteSession(get(), get(), get(), get(), get(), CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) }
    viewModel { params -> ReaderViewModel(params.get(), get(), get(), get(), get()) }
}
