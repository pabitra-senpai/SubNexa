package com.subnexa.app

import android.app.Application
import android.os.StrictMode
import dagger.hilt.android.HiltAndroidApp

/** Application entry point. StrictMode is enabled in debug builds (F-7). */
@HiltAndroidApp
class SubNexaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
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
