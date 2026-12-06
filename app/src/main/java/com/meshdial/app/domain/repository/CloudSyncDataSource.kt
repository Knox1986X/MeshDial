package com.meshdial.app.domain.repository

import com.meshdial.app.domain.model.SyncAccount

/**
 * Seam between MeshDial and the platform/cloud contact synchronisation.
 *
 * The production implementation (`AndroidCloudSyncDataSource`) delegates to
 * the Android sync framework (`ContentResolver.requestSync` for the
 * `com.android.contacts` authority), which hands the work to the account's
 * own sync adapter — Google Contacts sync for `com.google` accounts,
 * Exchange ActiveSync for `com.android.exchange`, and so on.
 *
 * A direct CardDAV client can later be added behind this same interface
 * (scheduled from the existing `WorkManager` worker) without touching the
 * UI or [ContactsRepository] callers.
 */
interface CloudSyncDataSource {

    /** Requests an immediate (manual/expedited) sync of [account]. */
    suspend fun syncNow(account: SyncAccount)

    /** (Re)schedules the periodic background contacts sync. */
    fun schedulePeriodicSync()

    /** Cancels the periodic background contacts sync. */
    fun cancelPeriodicSync()
}
