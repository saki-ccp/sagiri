package me.atri

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import me.atri.di.appModule
import me.atri.di.networkModule
import me.atri.di.repositoryModule
import me.atri.di.viewModelModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class AtriApplication : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()

        startKoin {
            androidContext(this@AtriApplication)
            modules(appModule, networkModule, repositoryModule, viewModelModule)
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this).build()
    }
}
