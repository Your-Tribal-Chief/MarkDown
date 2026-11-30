package dev.markforge.app

import android.app.Application
import dev.markforge.app.di.appModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class MarkForgeApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@MarkForgeApplication)
            modules(appModule)
        }
    }
}
