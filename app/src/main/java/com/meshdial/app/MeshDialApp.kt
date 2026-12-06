package com.meshdial.app

import android.app.Application
import com.meshdial.app.data.preferences.UserPreferences
import com.meshdial.app.di.appModule
import com.meshdial.app.domain.repository.CloudSyncDataSource
import com.meshdial.app.telecom.CallNotificationManager
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin

/**
 * Application entry point: boots the Koin graph, creates the call
 * notification channel and (re)schedules the periodic contacts sync.
 */
class MeshDialApp : Application() {

    override fun onCreate() {
        super.onCreate()

        startKoin {
            androidLogger()
            androidContext(this@MeshDialApp)
            modules(appModule(applicationContext))
        }

        try {
            val koin = GlobalContext.get()
            koin.get<CallNotificationManager>().ensureChannels()

            val preferences: UserPreferences = koin.get()
            if (preferences.autoSyncEnabled) {
                koin.get<CloudSyncDataSource>().schedulePeriodicSync()
            }
        } catch (e: Exception) {
            // Never crash cold start because of an auxiliary init step;
            // the onboarding screen surfaces any real problem to the user.
        }
    }
}
