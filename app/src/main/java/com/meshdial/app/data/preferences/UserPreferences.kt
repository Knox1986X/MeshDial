package com.meshdial.app.data.preferences

import android.content.Context
import android.content.SharedPreferences
import com.meshdial.app.domain.model.SyncAccount

/**
 * Tiny `SharedPreferences` wrapper for the few settings MeshDial persists:
 * the selected sync account, onboarding completion and periodic sync.
 *
 * Plain SharedPreferences (instead of DataStore) keeps the dependency
 * surface and cold-start cost minimal on the target device. The
 * `WorkManager` worker reads the same file through the constants below.
 */
class UserPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** The mail account that owns all contacts, or null before setup. */
    fun selectedAccount(): SyncAccount? {
        val name = prefs.getString(KEY_ACCOUNT_NAME, null)
        val type = prefs.getString(KEY_ACCOUNT_TYPE, null)
        return if (!name.isNullOrBlank() && !type.isNullOrBlank()) {
            SyncAccount(name = name, type = type)
        } else {
            null
        }
    }

    fun saveSelectedAccount(account: SyncAccount?) {
        prefs.edit()
            .putString(KEY_ACCOUNT_NAME, account?.name)
            .putString(KEY_ACCOUNT_TYPE, account?.type)
            .apply()
    }

    var onboardingCompleted: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_DONE, false)
        set(value) {
            prefs.edit().putBoolean(KEY_ONBOARDING_DONE, value).apply()
        }

    /** Whether the periodic WorkManager contacts sync is enabled. */
    var autoSyncEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_SYNC, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_SYNC, value).apply()
        }

    companion object {
        const val PREFS_NAME = "meshdial_prefs"
        const val KEY_ACCOUNT_NAME = "sync_account_name"
        const val KEY_ACCOUNT_TYPE = "sync_account_type"
        const val KEY_ONBOARDING_DONE = "onboarding_completed"
        const val KEY_AUTO_SYNC = "auto_sync_enabled"

        /** Reads the selected account without constructing [UserPreferences] (for workers). */
        fun readSelectedAccount(context: Context): SyncAccount? {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val name = prefs.getString(KEY_ACCOUNT_NAME, null)
            val type = prefs.getString(KEY_ACCOUNT_TYPE, null)
            return if (!name.isNullOrBlank() && !type.isNullOrBlank()) {
                SyncAccount(name = name, type = type)
            } else {
                null
            }
        }
    }
}
