package com.meshdial.app.data.sync

import android.accounts.Account
import android.content.ContentResolver
import android.content.Context
import android.os.Bundle
import android.provider.ContactsContract
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.meshdial.app.data.preferences.UserPreferences
import com.meshdial.app.domain.model.SyncAccount
import com.meshdial.app.domain.repository.CloudSyncDataSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Production [CloudSyncDataSource]: delegates synchronisation to the
 * Android sync framework.
 *
 * `ContentResolver.requestSync` for the `com.android.contacts` authority
 * wakes the sync adapter bound to the account (Google Contacts sync for
 * `com.google`, Exchange for `com.android.exchange`, a CardDAV adapter
 * app if one is installed, ...). This is the correct low-power path on
 * HiOS: no own network stack, no wake locks held by MeshDial itself.
 */
class AndroidCloudSyncDataSource(context: Context) : CloudSyncDataSource {

    private val appContext: Context = context.applicationContext

    override suspend fun syncNow(account: SyncAccount) {
        withContext(Dispatchers.IO) {
            val androidAccount = Account(account.name, account.type)
            val extras = Bundle().apply {
                putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
                putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
            }
            ContentResolver.requestSync(
                androidAccount,
                ContactsContract.AUTHORITY,
                extras
            )
        }
    }

    override fun schedulePeriodicSync() {
        try {
            schedulePeriodicSyncInternal()
        } catch (e: Exception) {
            Log.e(TAG, "schedulePeriodicSync failed (non-fatal)", e)
        }
    }

    private fun schedulePeriodicSyncInternal() {
        val request = PeriodicWorkRequestBuilder<ContactsSyncWorker>(4, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    override fun cancelPeriodicSync() {
        try {
            WorkManager.getInstance(appContext).cancelUniqueWork(WORK_NAME)
        } catch (e: Exception) {
            Log.e(TAG, "cancelPeriodicSync failed (non-fatal)", e)
        }
    }

    companion object {
        private const val TAG = "MeshDialSync"
        const val WORK_NAME = "meshdial_contacts_sync"
    }
}

/**
 * Periodic worker that asks the platform to sync the selected mail
 * account's contacts. Runs only with connectivity and is rescheduled by
 * WorkManager across reboots, which is exactly what HiOS's battery
 * restrictions require.
 */
class ContactsSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val account = UserPreferences.readSelectedAccount(applicationContext)
            ?: return Result.success() // Nothing selected yet — nothing to sync.
        return try {
            AndroidCloudSyncDataSource(applicationContext).syncNow(account)
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
