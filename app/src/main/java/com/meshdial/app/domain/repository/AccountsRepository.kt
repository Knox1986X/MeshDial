package com.meshdial.app.domain.repository

import com.meshdial.app.domain.model.SyncAccount

/**
 * Discovers mail/cloud accounts on the device via `AccountManager`.
 *
 * Only account types that actually own an Android contacts sync adapter
 * are reported (Google, Exchange-style accounts, ...), because MeshDial
 * needs an account the system can synchronise contacts for.
 */
interface AccountsRepository {

    /**
     * All sync-capable accounts currently present on the device.
     * Empty when `GET_ACCOUNTS` is denied or no mail account is signed in.
     */
    fun getAvailableAccounts(): List<SyncAccount>
}
