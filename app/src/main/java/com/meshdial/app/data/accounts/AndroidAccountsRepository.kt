package com.meshdial.app.data.accounts

import android.accounts.AccountManager
import android.content.Context
import android.util.Log
import com.meshdial.app.domain.model.SyncAccount
import com.meshdial.app.domain.repository.AccountsRepository

/**
 * [AccountsRepository] based on `AccountManager.getAccountsByType`.
 *
 * Only account types known to own a contacts sync adapter are probed.
 * `GET_ACCOUNTS` is required to enumerate other apps' accounts; without
 * it `getAccountsByType` throws `SecurityException` and an empty list is
 * returned (the UI then prompts for the permission).
 */
class AndroidAccountsRepository(context: Context) : AccountsRepository {

    private val appContext: Context = context.applicationContext

    override fun getAvailableAccounts(): List<SyncAccount> {
        val accountManager = appContext.getSystemService(Context.ACCOUNT_SERVICE)
            as? AccountManager ?: return emptyList()

        val found = linkedSetOf<SyncAccount>()
        for (type in KNOWN_SYNC_ACCOUNT_TYPES) {
            try {
                accountManager.getAccountsByType(type).forEach { account ->
                    found.add(SyncAccount(name = account.name, type = account.type))
                }
            } catch (e: Exception) {
                // GET_ACCOUNTS denied (SecurityException) or an OEM AccountManager
                // quirk — surfaced to the user as "no accounts".
                Log.e(TAG, "getAccountsByType($type) failed", e)
            }
        }
        return found.sortedBy { it.name.lowercase() }
    }

    companion object {
        private const val TAG = "MeshDialAccounts"

        /**
         * Account types with a contacts sync adapter on stock Android/HiOS:
         * Google (Gmail), AOSP Exchange, and Microsoft work accounts.
         */
        val KNOWN_SYNC_ACCOUNT_TYPES: List<String> = listOf(
            SyncAccount.TYPE_GOOGLE,
            "com.android.exchange",
            "com.microsoft.worksaccount"
        )
    }
}
