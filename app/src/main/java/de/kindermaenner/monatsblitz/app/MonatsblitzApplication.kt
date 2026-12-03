package de.kindermaenner.monatsblitz.app

import android.app.Application
import de.kindermaenner.monatsblitz.infrastructure.diagnostics.CrashReportStore

class MonatsblitzApplication : Application() {
    lateinit var appContainer: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()

        CrashReportStore.installUncaughtExceptionHandler(this)
        appContainer = AppContainer(this)
    }
}