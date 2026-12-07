package com.meshdial.app

import android.app.Application
import android.os.Process
import android.util.Log
import com.meshdial.app.data.preferences.UserPreferences
import com.meshdial.app.di.appModule
import com.meshdial.app.domain.repository.CloudSyncDataSource
import com.meshdial.app.telecom.CallNotificationManager
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import java.io.File
import java.util.Date

/**
 * Application entry point: installs the crash logger first (so even a
 * startup failure leaves a stack trace in
 * `Android/data/com.meshdial.app/files/meshdial_crash.log`), then boots
 * the Koin graph, creates the call notification channel and (re)schedules
 * the periodic contacts sync. Every auxiliary step is guarded: a failure
 * there must never take the whole app down at cold start.
 */
class MeshDialApp : Application() {

    override fun onCreate() {
        super.onCreate()

        installCrashLogger()

        try {
            startKoin {
                androidLogger()
                androidContext(this@MeshDialApp)
                modules(appModule(applicationContext))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Koin failed to start; main UI will show its fallback screen", e)
            return
        }

        try {
            val koin = GlobalContext.get()
            koin.get<CallNotificationManager>().ensureChannels()

            val preferences: UserPreferences = koin.get()
            if (preferences.autoSyncEnabled) {
                koin.get<CloudSyncDataSource>().schedulePeriodicSync()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Post-init step failed (non-fatal)", e)
        }
    }

    /**
     * Writes every uncaught exception (with stack trace) to
     * `meshdial_crash.log` in the app-specific external files dir — readable
     * over USB / file manager without root — then delegates to the previous
     * handler so the platform still terminates the process normally.
     */
    private fun installCrashLogger() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                writeCrashLog(error)
            } catch (ignored: Exception) {
                // Logging must never mask the original failure.
            }
            if (previous != null) {
                previous.uncaughtException(thread, error)
            } else {
                Process.killProcess(Process.myPid())
                Runtime.getRuntime().exit(10)
            }
        }
    }

    private fun writeCrashLog(error: Throwable) {
        val trace = Log.getStackTraceString(error)
        Log.e(TAG, "Uncaught exception:\n$trace")
        val dir = getExternalFilesDir(null) ?: filesDir
        try {
            File(dir, CRASH_LOG_NAME).appendText("\n=== ${Date()} ===\n$trace\n")
        } catch (ignored: Exception) {
            // Fall through: Log.e above already captured the trace.
        }
    }

    companion object {
        private const val TAG = "MeshDialApp"

        /** Crash log file name inside the app-specific external files dir. */
        const val CRASH_LOG_NAME = "meshdial_crash.log"
    }
}
