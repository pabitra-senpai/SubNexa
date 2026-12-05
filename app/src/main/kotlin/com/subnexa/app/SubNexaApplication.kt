package com.subnexa.app

import android.app.Application
import android.os.StrictMode
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.subnexa.app.diagnostics.DiagnosticLog
import com.subnexa.app.service.UpdateScheduler
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

/** Application entry point with StrictMode (debug) and Hilt WorkManager wiring. */
@HiltAndroidApp
class SubNexaApplication : Application(), Configuration.Provider {
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        DiagnosticLog.append(
            this,
            "app",
            "start version=${BuildConfig.VERSION_CODE} variant=${BuildConfig.VARIANT}"
        )
        UpdateScheduler.schedule(this, wifiOnly = true, replace = false)
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .detectNetwork()
                    .penaltyLog()
                    .build()
            )
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectLeakedClosableObjects()
                    .penaltyLog()
                    .build()
            )
        }
    }
}
