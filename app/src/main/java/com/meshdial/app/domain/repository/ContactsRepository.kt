package com.meshdial.app.domain.repository

import com.meshdial.app.domain.model.Contact
import com.meshdial.app.domain.model.SyncAccount
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

/**
 * Reactive access to contacts that live inside the user-selected mail
 * account.
 *
 * Implementations must:
 *  - read through `ContactsContract` (`ContentResolver`),
 *  - filter by account (`RawContacts.ACCOUNT_NAME` / `ACCOUNT_TYPE`),
 *  - keep [contacts] up to date when a background mail sync changes the
 *    provider (via a `ContentObserver`),
 *  - create raw contacts with an explicit account so the system sync
 *    adapter pushes them to the cloud instead of storing them locally.
 */
interface ContactsRepository {

    /** Latest snapshot of the (account-filtered) address book. */
    val contacts: StateFlow<List<Contact>>

    /**
     * Starts observing the contacts provider for the given [scope].
     * Idempotent: repeated calls while already observing are no-ops.
     */
    fun observeIn(scope: CoroutineScope)

    /** Stops the underlying `ContentObserver`, if any. */
    fun stopObserving()

    /** Re-reads the provider and publishes the result to [contacts]. */
    suspend fun refresh()

    /**
     * Creates a new raw contact inside [account] and returns its raw id.
     * The insert is a single `applyBatch` call: raw contact (with
     * `ACCOUNT_NAME`/`ACCOUNT_TYPE`), structured name, phones and emails.
     */
    suspend fun createContact(
        account: SyncAccount,
        displayName: String,
        phones: List<String>,
        emails: List<String>
    ): Result<Long>

    /**
     * Rewrites name/phones/emails of the raw contact [rawContactId].
     * The owning account is intentionally left unchanged.
     */
    suspend fun updateContact(
        rawContactId: Long,
        displayName: String,
        phones: List<String>,
        emails: List<String>
    ): Result<Unit>

    /** Deletes the raw contact [rawContactId] (and its data rows). */
    suspend fun deleteContact(rawContactId: Long): Result<Unit>
}
