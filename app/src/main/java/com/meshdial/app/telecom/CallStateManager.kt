package com.meshdial.app.telecom

import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.VideoProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Immutable snapshot of the ongoing call for the UI layer.
 *
 * The framework `Call` object itself is kept inside [CallStateManager];
 * the UI only ever sees this value type, so Compose recomposes exactly
 * when caller info or call state changes — never on unrelated frames.
 */
data class CallUiState(
    val number: String,
    val callerName: String?,
    val state: Int,
    val isIncoming: Boolean,
    /** `Call.STATE_*` value at publish time (ringing, active, holding...). */
    val connectTimeMillis: Long
) {
    val displayTitle: String
        get() = when {
            !callerName.isNullOrBlank() -> callerName
            number.isNotBlank() -> number
            else -> "Неизвестный номер"
        }

    val isRinging: Boolean
        get() = state == Call.STATE_RINGING

    val isActive: Boolean
        get() = state == Call.STATE_ACTIVE

    val isEnded: Boolean
        get() = state == Call.STATE_DISCONNECTED ||
            state == Call.STATE_DISCONNECTING
}

/**
 * Owns the current `android.telecom.Call` and republishes it as flows.
 *
 * Registered as a Koin singleton; the framework-created
 * [MeshDialInCallService] and `InCallActivity` both pull the same instance
 * from the Koin graph, which guarantees a single source of truth for the
 * ongoing call across the whole (single) process.
 */
class CallStateManager {

    private val _uiState = MutableStateFlow<CallUiState?>(null)

    /** Current call snapshot, or null when no call exists. */
    val uiState: StateFlow<CallUiState?> = _uiState.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _isSpeakerphone = MutableStateFlow(false)
    val isSpeakerphone: StateFlow<Boolean> = _isSpeakerphone.asStateFlow()

    private val calls = mutableListOf<Call>()
    private var inCallService: InCallService? = null

    private val callback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            publish(call)
        }

        override fun onDetailsChanged(call: Call, details: Call.Details) {
            publish(call)
        }
    }

    /** Called by the InCallService for every `onCallAdded`. */
    fun onCallAdded(call: Call) {
        calls.add(call)
        call.registerCallback(callback)
        publish(call)
    }

    /** Called by the InCallService for every `onCallRemoved`. */
    fun onCallRemoved(call: Call) {
        call.unregisterCallback(callback)
        calls.remove(call)
        val next = calls.lastOrNull()
        if (next != null) {
            publish(next)
        } else {
            _uiState.value = null
            _isMuted.value = false
            _isSpeakerphone.value = false
        }
    }

    /** The service binds itself so audio routing can go through it. */
    fun bindService(service: InCallService) {
        inCallService = service
    }

    fun unbindService(service: InCallService) {
        if (inCallService === service) inCallService = null
    }

    /** Keeps mute/speaker UI in sync with `onCallAudioStateChanged`. */
    fun onAudioStateChanged(audioState: CallAudioState?) {
        if (audioState == null) return
        _isMuted.value = audioState.isMuted
        _isSpeakerphone.value = audioState.route == CallAudioState.ROUTE_SPEAKER
    }

    // ------------------------------------------------------------------
    // Call controls (invoked from InCallViewModel)
    // ------------------------------------------------------------------

    fun answer() {
        currentCall()?.answer(VideoProfile.STATE_AUDIO_ONLY)
    }

    /** Rejects an incoming call; ends an established one. */
    fun rejectOrDisconnect() {
        val call = currentCall() ?: return
        if (call.state == Call.STATE_RINGING) {
            call.reject(false, null)
        } else {
            call.disconnect()
        }
    }

    fun disconnect() {
        currentCall()?.disconnect()
    }

    fun setMuted(muted: Boolean) {
        inCallService?.setMuted(muted)
        _isMuted.value = muted
    }

    @Suppress("DEPRECATION") // setAudioRoute remains the public speaker switch for InCallService.
    fun setSpeakerphone(enabled: Boolean) {
        val service = inCallService ?: return
        val route = if (enabled) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_EARPIECE
        service.setAudioRoute(route)
        _isSpeakerphone.value = enabled
    }

    fun playDtmfTone(digit: Char) {
        currentCall()?.playDtmfTone(digit)
    }

    fun stopDtmfTone() {
        currentCall()?.stopDtmfTone()
    }

    // ------------------------------------------------------------------

    private fun currentCall(): Call? = calls.lastOrNull()

    private fun publish(call: Call) {
        _uiState.value = buildUiState(call)
    }

    companion object {
        fun buildUiState(call: Call): CallUiState {
            val details = call.details
            val handle = details.handle
            val number = handle?.schemeSpecificPart.orEmpty()
            val isIncoming = try {
                details.callDirection == Call.Details.DIRECTION_INCOMING
            } catch (e: Exception) {
                false
            } || call.state == Call.STATE_RINGING
            return CallUiState(
                number = number,
                callerName = details.callerDisplayName,
                state = call.state,
                isIncoming = isIncoming,
                connectTimeMillis = details.connectTimeMillis
            )
        }
    }
}
