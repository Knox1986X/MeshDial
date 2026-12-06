package com.meshdial.app.domain.model

/** Direction/result of a call-log row, mapped from `CallLog.Calls` types. */
enum class CallType {
    INCOMING,
    OUTGOING,
    MISSED,
    REJECTED,
    VOICEMAIL,
    UNKNOWN
}

/**
 * One row of the system call log (`CallLog.Calls.CONTENT_URI`).
 *
 * [name] is the cached display name resolved by the system provider; it is
 * null when the number is not in the address book.
 */
data class CallLogEntry(
    val id: Long,
    val number: String,
    val name: String?,
    val type: CallType,
    val dateMillis: Long,
    val durationSeconds: Long
) {
    val displayTitle: String
        get() = if (!name.isNullOrBlank()) name else number

    val isMissed: Boolean
        get() = type == CallType.MISSED || type == CallType.REJECTED
}
