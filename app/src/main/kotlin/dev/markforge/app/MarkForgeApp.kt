package dev.markforge.app

import android.app.Application
import dev.markforge.app.di.appModule
import dev.markforge.core.data.di.dataModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class MarkForgeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@MarkForgeApp)
            modules(dataModule, appModule)
        }
    }
}
