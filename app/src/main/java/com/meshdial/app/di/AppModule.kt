package com.meshdial.app.di

import android.content.Context
import com.meshdial.app.data.accounts.AndroidAccountsRepository
import com.meshdial.app.data.calllog.AndroidCallLogRepository
import com.meshdial.app.data.contacts.AndroidContactsRepository
import com.meshdial.app.data.preferences.UserPreferences
import com.meshdial.app.data.sync.AndroidCloudSyncDataSource
import com.meshdial.app.domain.repository.AccountsRepository
import com.meshdial.app.domain.repository.CallLogRepository
import com.meshdial.app.domain.repository.CloudSyncDataSource
import com.meshdial.app.domain.repository.ContactsRepository
import com.meshdial.app.telecom.CallNotificationManager
import com.meshdial.app.telecom.CallStateManager
import org.koin.dsl.module

/**
 * Koin graph for MeshDial.
 *
 * Koin (instead of Hilt/Dagger) keeps the build fast and the memory
 * footprint low on the build host. Everything is a `single`: repositories
 * are stateless facades over `ContentResolver`, and [CallStateManager]
 * must be a single instance shared by the InCallService and the UI.
 *
 * The [Context] is passed explicitly (the Application's context) so the
 * module definition never depends on Koin's Android context plumbing.
 */
fun appModule(appContext: Context) = module {

    single { UserPreferences(appContext) }

    // Telecom layer — one call at a time is tracked by this singleton.
    single { CallStateManager() }
    single { CallNotificationManager(appContext) }

    // Data layer.
    single<ContactsRepository> {
        AndroidContactsRepository(appContext, get())
    }
    single<CallLogRepository> {
        AndroidCallLogRepository(appContext)
    }
    single<AccountsRepository> {
        AndroidAccountsRepository(appContext)
    }
    single<CloudSyncDataSource> {
        AndroidCloudSyncDataSource(appContext)
    }
}
