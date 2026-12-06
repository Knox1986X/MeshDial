package com.meshdial.app.domain.model

/**
 * A phone number belonging to a [Contact].
 *
 * [type] mirrors `ContactsContract.CommonDataKinds.Phone` type constants
 * (1 = home, 2 = mobile, 3 = work, ...) so the data layer can pass values
 * through without a mapping table.
 */
data class PhoneNumber(
    val number: String,
    val type: Int = 2 // Phone.TYPE_MOBILE
)

/**
 * An aggregated contact as shown by the dialer.
 *
 * [rawContactId] is the id of the underlying raw contact inside the bound
 * mail account; it is the id used for edits/deletes through
 * `ContentProviderOperation`. [accountName]/[accountType] describe the
 * account this contact lives in (e.g. the user's Gmail address and
 * `"com.google"`) and are never null for contacts shown by MeshDial.
 */
data class Contact(
    val id: Long,
    val rawContactId: Long,
    val displayName: String,
    val phones: List<PhoneNumber> = emptyList(),
    val emails: List<String> = emptyList(),
    val accountName: String? = null,
    val accountType: String? = null,
    val starred: Boolean = false
) {
    val primaryPhone: String?
        get() = phones.firstOrNull()?.number

    /** Digits-only form used for fast dialpad matching. */
    fun normalizedPhones(): List<String> = phones.map { PhoneNumberNormalizer.normalize(it.number) }
}

/** Small pure helpers shared by dialpad search and call-log matching. */
object PhoneNumberNormalizer {

    fun normalize(raw: String): String = raw.filter { it.isDigit() }

    /** `123` matches `+7 (912) 345-67-89` when the normalized number contains it. */
    fun matchesDigits(number: String, queryDigits: String): Boolean {
        if (queryDigits.isEmpty()) return false
        val normalized = normalize(number)
        return normalized.contains(queryDigits) ||
            // Tolerate the Russian trunk prefix: 8... vs +7...
            (normalized.startsWith("8") && normalized.drop(1).startsWith(queryDigits.trimStart('7', '8')))
    }
}
