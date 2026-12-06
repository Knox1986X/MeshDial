package com.meshdial.app.telecom

import android.content.Intent
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import com.meshdial.app.InCallActivity
import org.koin.core.context.GlobalContext

/**
 * Telecom `InCallService` bound by the system while MeshDial is the
 * default dialer (requires the `android.telecom.IN_CALL_SERVICE_UI`
 * meta-data and `BIND_INCALL_SERVICE` permission from the manifest).
 *
 * Responsibilities: forward call lifecycle/audio events into
 * [CallStateManager], keep the call notification up to date, and bring
 * `InCallActivity` to the foreground for ringing/outgoing calls. The
 * notification's full-screen intent is the reliable wake-up path over
 * the lock screen; the direct `startActivity` is a best-effort shortcut
 * that Android's background-start rules may ignore.
 */
class MeshDialInCallService : InCallService() {

    private val callStateManager: CallStateManager by lazy {
        GlobalContext.get().get()
    }
    private val notificationManager: CallNotificationManager by lazy {
        GlobalContext.get().get()
    }

    private val callCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            refreshNotification()
        }

        override fun onDetailsChanged(call: Call, details: Call.Details) {
            refreshNotification()
        }
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        callStateManager.onCallAdded(call)
        callStateManager.bindService(this)
        call.registerCallback(callCallback)
        refreshNotification()
        launchInCallUi()
    }

    override fun onCallRemoved(call: Call) {
        call.unregisterCallback(callCallback)
        callStateManager.onCallRemoved(call)
        callStateManager.unbindService(this)
        if (callStateManager.uiState.value == null) {
            notificationManager.cancel()
        } else {
            refreshNotification()
        }
        super.onCallRemoved(call)
    }

    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        super.onCallAudioStateChanged(audioState)
        callStateManager.onAudioStateChanged(audioState)
    }

    private fun refreshNotification() {
        val state = callStateManager.uiState.value ?: return
        if (state.isEnded) {
            notificationManager.cancel()
        } else {
            notificationManager.showCallNotification(state)
        }
    }

    private fun launchInCallUi() {
        val intent = Intent(this, InCallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        try {
            startActivity(intent)
        } catch (e: Exception) {
            // Blocked by background-activity-start restrictions; the
            // full-screen-intent notification remains as the wake-up path.
        }
    }
}
