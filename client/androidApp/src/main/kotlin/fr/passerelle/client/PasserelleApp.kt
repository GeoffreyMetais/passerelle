package fr.passerelle.client

import android.app.Application
import android.content.Context
import fr.passerelle.client.di.initKoin
import org.koin.dsl.module

class PasserelleApp : Application() {
    override fun onCreate() {
        super.onCreate()
        initKoin {
            modules(
                module {
                    single<Context> { this@PasserelleApp.applicationContext }
                },
            )
        }
    }
}
