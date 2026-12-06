package com.meshdial.app.domain.repository

import com.meshdial.app.domain.model.CallLogEntry

/** Read/write access to the system call history (`CallLog.Calls`). */
interface CallLogRepository {

    /**
     * Returns up to [limit] most recent entries, newest first.
     * Returns an empty list when `READ_CALL_LOG` is not granted.
     */
    suspend fun getCallLog(limit: Int = 200): List<CallLogEntry>

    /** Deletes a single entry. Returns true when a row was removed. */
    suspend fun deleteCallLogEntry(id: Long): Boolean
}
