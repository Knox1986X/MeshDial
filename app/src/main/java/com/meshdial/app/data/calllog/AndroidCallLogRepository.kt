package com.meshdial.app.data.calllog

import android.content.ContentUris
import android.content.Context
import android.provider.CallLog
import android.util.Log
import com.meshdial.app.domain.model.CallLogEntry
import com.meshdial.app.domain.model.CallType
import com.meshdial.app.domain.repository.CallLogRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [CallLogRepository] backed by `CallLog.Calls`.
 *
 * Reads are one query ordered by date (newest first). The limit is applied
 * while iterating the cursor instead of the fragile `LIMIT` sort-order
 * suffix, which some OEM providers (HiOS) reject. Every failure is caught
 * and logged: a broken call-log read must never crash the dialer.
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
                resolver.query(
                    CallLog.Calls.CONTENT_URI,
                    projection,
                    null,
                    null,
                    "${CallLog.Calls.DATE} DESC"
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(CallLog.Calls._ID)
                    val numberIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
                    val nameIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.CACHED_NAME)
                    val typeIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.TYPE)
                    val dateIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.DATE)
                    val durationIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.DURATION)
                    while (cursor.moveToNext() && entries.size < limit) {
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
            } catch (e: Exception) {
                // No READ_CALL_LOG permission yet, or an OEM provider quirk —
                // the UI shows its empty state either way.
                Log.e(TAG, "getCallLog failed, returning ${entries.size} entries", e)
            }
            entries
        }

    override suspend fun deleteCallLogEntry(id: Long): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val uri = ContentUris.withAppendedId(CallLog.Calls.CONTENT_URI, id)
                resolver.delete(uri, null, null) > 0
            } catch (e: Exception) {
                Log.e(TAG, "deleteCallLogEntry($id) failed", e)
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

    private companion object {
        const val TAG = "MeshDialCallLog"
    }
}
