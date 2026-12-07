package com.meshdial.app.data.contacts

import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import com.meshdial.app.data.preferences.UserPreferences
import com.meshdial.app.domain.model.Contact
import com.meshdial.app.domain.model.PhoneNumber
import com.meshdial.app.domain.model.SyncAccount
import com.meshdial.app.domain.repository.ContactsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * [ContactsRepository] backed by `ContactsContract`.
 *
 * Reads are filtered to the account stored in [UserPreferences] (the mail
 * account picked during onboarding): a raw contact is only visible when
 * its `ACCOUNT_NAME`/`ACCOUNT_TYPE` match. Writes always create the raw
 * contact *inside* that account, so the platform sync adapter replicates
 * changes to the mailbox instead of leaving device-local copies.
 */
class AndroidContactsRepository(
    context: Context,
    private val preferences: UserPreferences
) : ContactsRepository {

    private companion object {
        const val TAG = "MeshDialContacts"
    }

    private val appContext: Context = context.applicationContext
    private val resolver = appContext.contentResolver

    private val _contacts = MutableStateFlow<List<Contact>>(emptyList())
    override val contacts: StateFlow<List<Contact>> = _contacts.asStateFlow()

    @Volatile
    private var observer: ContentObserver? = null

    // ------------------------------------------------------------------
    // Observation
    // ------------------------------------------------------------------

    override fun observeIn(scope: CoroutineScope) {
        if (observer != null) return
        val contentObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                // A background mail sync just changed the provider; re-read
                // off the main thread and publish a fresh snapshot.
                scope.launch { refresh() }
            }
        }
        try {
            resolver.registerContentObserver(Contacts.CONTENT_URI, true, contentObserver)
            resolver.registerContentObserver(RawContacts.CONTENT_URI, true, contentObserver)
            observer = contentObserver
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register contacts observer (non-fatal)", e)
        }
    }

    override fun stopObserving() {
        observer?.let { resolver.unregisterContentObserver(it) }
        observer = null
    }

    // ------------------------------------------------------------------
    // Reads
    // ------------------------------------------------------------------

    override suspend fun refresh() {
        val loaded = withContext(Dispatchers.IO) {
            runCatching { loadContacts() }
                .onFailure { Log.e(TAG, "loadContacts failed", it) }
                .getOrDefault(emptyList())
        }
        _contacts.value = loaded
    }

    private data class RawInfo(
        val rawContactId: Long,
        val accountName: String?,
        val accountType: String?
    )

    private fun loadContacts(): List<Contact> {
        val account = preferences.selectedAccount()

        // 1) Raw contacts that belong to the selected mail account.
        //    When no account is selected yet (fresh install) every raw
        //    contact is considered; onboarding gates the UI in that state.
        val rawByContactId = mutableMapOf<Long, RawInfo>()
        try {
            val projection = arrayOf(
                RawContacts._ID,
                RawContacts.CONTACT_ID,
                RawContacts.ACCOUNT_NAME,
                RawContacts.ACCOUNT_TYPE
            )
            val selection: String?
            val selectionArgs: Array<String>?
            if (account != null) {
                selection = "${RawContacts.ACCOUNT_NAME} = ? AND ${RawContacts.ACCOUNT_TYPE} = ?"
                selectionArgs = arrayOf(account.name, account.type)
            } else {
                selection = null
                selectionArgs = null
            }
            resolver.query(RawContacts.CONTENT_URI, projection, selection, selectionArgs, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val rawId = cursor.getLong(0)
                    val contactId = cursor.getLong(1)
                    if (!rawByContactId.containsKey(contactId)) {
                        rawByContactId[contactId] = RawInfo(
                            rawContactId = rawId,
                            accountName = cursor.getString(2),
                            accountType = cursor.getString(3)
                        )
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Contacts provider query failed", e)
            return emptyList()
        }
        if (rawByContactId.isEmpty()) return emptyList()

        // 2) Display names for the aggregated contacts.
        val names = mutableMapOf<Long, String>()
        try {
            val projection = arrayOf(Contacts._ID, Contacts.DISPLAY_NAME_PRIMARY)
            resolver.query(Contacts.CONTENT_URI, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    if (rawByContactId.containsKey(id)) {
                        names[id] = cursor.getString(1) ?: ""
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Contacts provider query failed", e)
            return emptyList()
        }

        // 3) Phones + emails in a single Data-table query.
        val phonesByContact = mutableMapOf<Long, MutableList<PhoneNumber>>()
        val emailsByContact = mutableMapOf<Long, MutableList<String>>()
        try {
            val projection = arrayOf(
                Data.CONTACT_ID,
                Data.MIMETYPE,
                Data.DATA1,
                Data.DATA2
            )
            val selection = "${Data.MIMETYPE} IN (?, ?)"
            val selectionArgs = arrayOf(Phone.CONTENT_ITEM_TYPE, Email.CONTENT_ITEM_TYPE)
            resolver.query(Data.CONTENT_URI, projection, selection, selectionArgs, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val contactId = cursor.getLong(0)
                    if (!rawByContactId.containsKey(contactId)) continue
                    val mimeType = cursor.getString(1)
                    val value = cursor.getString(2) ?: continue
                    when (mimeType) {
                        Phone.CONTENT_ITEM_TYPE -> {
                            val type = cursor.getInt(3)
                            phonesByContact.getOrPut(contactId) { mutableListOf() }
                                .add(PhoneNumber(number = value, type = type))
                        }
                        Email.CONTENT_ITEM_TYPE -> {
                            emailsByContact.getOrPut(contactId) { mutableListOf() }.add(value)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Contacts provider query failed", e)
            return emptyList()
        }

        return names.entries.mapNotNull { (contactId, displayName) ->
            val raw = rawByContactId[contactId] ?: return@mapNotNull null
            Contact(
                id = contactId,
                rawContactId = raw.rawContactId,
                displayName = displayName.ifBlank { phonesByContact[contactId]?.firstOrNull()?.number ?: "Без имени" },
                phones = phonesByContact[contactId].orEmpty(),
                emails = emailsByContact[contactId].orEmpty(),
                accountName = raw.accountName,
                accountType = raw.accountType
            )
        }.sortedWith(
            compareBy(String.CASE_INSENSITIVE_ORDER) { it.displayName }
        )
    }

    // ------------------------------------------------------------------
    // Writes
    // ------------------------------------------------------------------

    override suspend fun createContact(
        account: SyncAccount,
        displayName: String,
        phones: List<String>,
        emails: List<String>
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val ops = ArrayList<ContentProviderOperation>()

            // Raw contact bound to the mail account: ACCOUNT_NAME/TYPE are
            // what make the platform sync adapter push this contact to the
            // cloud mailbox instead of keeping a device-local copy.
            ops.add(
                ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                    .withValue(RawContacts.ACCOUNT_NAME, account.name)
                    .withValue(RawContacts.ACCOUNT_TYPE, account.type)
                    .build()
            )
            ops.add(structuredNameInsert(displayName, backReferenceIndex = 0))
            phones.forEach { number ->
                ops.add(phoneInsert(number, backReferenceIndex = 0))
            }
            emails.forEach { email ->
                ops.add(emailInsert(email, backReferenceIndex = 0))
            }

            val results = resolver.applyBatch(ContactsContract.AUTHORITY, ops)
            val rawUri = results[0].uri
                ?: throw IllegalStateException("Contacts provider returned no URI for the new raw contact")
            ContentUris.parseId(rawUri)
        }
    }

    override suspend fun updateContact(
        rawContactId: Long,
        displayName: String,
        phones: List<String>,
        emails: List<String>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val ops = ArrayList<ContentProviderOperation>()
            val rawIdArg = rawContactId.toString()

            // Replace name/phones/emails wholesale: simpler and safer than
            // diffing rows, and keeps the owning account untouched.
            ops.add(
                ContentProviderOperation.newDelete(Data.CONTENT_URI)
                    .withSelection(
                        "${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} = ?",
                        arrayOf(rawIdArg, Phone.CONTENT_ITEM_TYPE)
                    )
                    .build()
            )
            ops.add(
                ContentProviderOperation.newDelete(Data.CONTENT_URI)
                    .withSelection(
                        "${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} = ?",
                        arrayOf(rawIdArg, Email.CONTENT_ITEM_TYPE)
                    )
                    .build()
            )
            ops.add(
                ContentProviderOperation.newDelete(Data.CONTENT_URI)
                    .withSelection(
                        "${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} = ?",
                        arrayOf(rawIdArg, StructuredName.CONTENT_ITEM_TYPE)
                    )
                    .build()
            )
            ops.add(structuredNameInsert(displayName, rawContactId = rawContactId))
            phones.forEach { number -> ops.add(phoneInsert(number, rawContactId = rawContactId)) }
            emails.forEach { email -> ops.add(emailInsert(email, rawContactId = rawContactId)) }

            resolver.applyBatch(ContactsContract.AUTHORITY, ops)
            Unit
        }
    }

    override suspend fun deleteContact(rawContactId: Long): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val uri = ContentUris.withAppendedId(RawContacts.CONTENT_URI, rawContactId)
                resolver.delete(uri, null, null)
                Unit
            }
        }

    // ------------------------------------------------------------------
    // Operation builders (create = back-reference to op 0, update = raw id)
    // ------------------------------------------------------------------

    private fun structuredNameInsert(
        displayName: String,
        backReferenceIndex: Int? = null,
        rawContactId: Long? = null
    ): ContentProviderOperation {
        val parts = displayName.trim().split(Regex("\\s+"), limit = 2)
        val builder = ContentProviderOperation.newInsert(Data.CONTENT_URI)
            .withValue(Data.MIMETYPE, StructuredName.CONTENT_ITEM_TYPE)
            .withValue(StructuredName.DISPLAY_NAME, displayName.trim())
            .withValue(StructuredName.GIVEN_NAME, parts.getOrElse(0) { "" })
            .withValue(StructuredName.FAMILY_NAME, parts.getOrElse(1) { "" })
        if (backReferenceIndex != null) {
            builder.withValueBackReference(Data.RAW_CONTACT_ID, backReferenceIndex)
        } else if (rawContactId != null) {
            builder.withValue(Data.RAW_CONTACT_ID, rawContactId)
        }
        return builder.build()
    }

    private fun phoneInsert(
        number: String,
        backReferenceIndex: Int? = null,
        rawContactId: Long? = null
    ): ContentProviderOperation {
        val builder = ContentProviderOperation.newInsert(Data.CONTENT_URI)
            .withValue(Data.MIMETYPE, Phone.CONTENT_ITEM_TYPE)
            .withValue(Phone.NUMBER, number.trim())
            .withValue(Phone.TYPE, Phone.TYPE_MOBILE)
        if (backReferenceIndex != null) {
            builder.withValueBackReference(Data.RAW_CONTACT_ID, backReferenceIndex)
        } else if (rawContactId != null) {
            builder.withValue(Data.RAW_CONTACT_ID, rawContactId)
        }
        return builder.build()
    }

    private fun emailInsert(
        email: String,
        backReferenceIndex: Int? = null,
        rawContactId: Long? = null
    ): ContentProviderOperation {
        val builder = ContentProviderOperation.newInsert(Data.CONTENT_URI)
            .withValue(Data.MIMETYPE, Email.CONTENT_ITEM_TYPE)
            .withValue(Email.ADDRESS, email.trim())
            .withValue(Email.TYPE, Email.TYPE_HOME)
        if (backReferenceIndex != null) {
            builder.withValueBackReference(Data.RAW_CONTACT_ID, backReferenceIndex)
        } else if (rawContactId != null) {
            builder.withValue(Data.RAW_CONTACT_ID, rawContactId)
        }
        return builder.build()
    }
}
