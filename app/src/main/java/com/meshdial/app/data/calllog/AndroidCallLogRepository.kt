package com.meshdial.app.data.calllog

import android.content.ContentUris
import android.content.Context
import android.provider.CallLog
import com.meshdial.app.domain.model.CallLogEntry
import com.meshdial.app.domain.model.CallType
import com.meshdial.app.domain.repository.CallLogRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [CallLogRepository] backed by `CallLog.Calls`.
 *
 * Reads are one indexed query ordered by date (newest first); no caching
 * layer is involved, which keeps memory use minimal on the target device.
 */
class AndroidCallLogRepository(context: Context) : CallLogRepository {

    private val resolver = context.applicationContext.contentResolver

    override suspend fun getCallLog(limit: Int): List<CallLogEntry> =
        withContext(Dispatchers.IO) {
            val entries = mutableListOf<CallLogEntry>()
            try {
                val projection = arrayOf(
                    CallLog.Calls._ID,
                    CallLog.Calls.NUMBER,
                    CallLog.Calls.CACHED_NAME,
                    CallLog.Calls.TYPE,
                    CallLog.Calls.DATE,
                    CallLog.Calls.DURATION
                )
                // The provider honours a LIMIT suffix on the sort order.
                val sortOrder = "${CallLog.Calls.DATE} DESC LIMIT $limit"
                resolver.query(
                    CallLog.Calls.CONTENT_URI,
                    projection,
                    null,
                    null,
                    sortOrder
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(CallLog.Calls._ID)
                    val numberIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
                    val nameIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.CACHED_NAME)
                    val typeIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.TYPE)
                    val dateIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.DATE)
                    val durationIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.DURATION)
                    while (cursor.moveToNext()) {
                        entries.add(
                            CallLogEntry(
                                id = cursor.getLong(idIdx),
                                number = cursor.getString(numberIdx) ?: "",
                                name = cursor.getString(nameIdx),
                                type = mapType(cursor.getInt(typeIdx)),
                                dateMillis = cursor.getLong(dateIdx),
                                durationSeconds = cursor.getLong(durationIdx)
                            )
                        )
                    }
                }
            } catch (e: SecurityException) {
                // READ_CALL_LOG not granted (yet) — caller shows empty state.
                return@withContext emptyList()
            } catch (e: IllegalArgumentException) {
                // Defensive: some OEM providers reject the LIMIT suffix.
                return@withContext entries
            }
            entries
        }

    override suspend fun deleteCallLogEntry(id: Long): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val uri = ContentUris.withAppendedId(CallLog.Calls.CONTENT_URI, id)
                resolver.delete(uri, null, null) > 0
            } catch (e: SecurityException) {
                false
            }
        }

    private fun mapType(type: Int): CallType = when (type) {
        CallLog.Calls.INCOMING_TYPE -> CallType.INCOMING
        CallLog.Calls.OUTGOING_TYPE -> CallType.OUTGOING
        CallLog.Calls.MISSED_TYPE -> CallType.MISSED
        CallLog.Calls.REJECTED_TYPE -> CallType.REJECTED
        CallLog.Calls.VOICEMAIL_TYPE -> CallType.VOICEMAIL
        else -> CallType.UNKNOWN
    }
}
