package dev.markforge.app

import android.app.Application
import dev.markforge.app.di.appModule
import dev.markforge.core.data.di.dataModule
import dev.markforge.feature.latex.di.latexModule
import dev.markforge.feature.markdown.di.markdownModule
import dev.markforge.feature.pdf.di.pdfModule
import dev.markforge.feature.settings.di.settingsModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin

class MarkForgeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
        // Guard: test runners (and some process restarts) can create the Application more than once.
        if (GlobalContext.getOrNull() == null) {
            startKoin {
                androidContext(this@MarkForgeApp)
                modules(dataModule, markdownModule, latexModule, pdfModule, settingsModule, appModule)
            }
        }
    }
}
