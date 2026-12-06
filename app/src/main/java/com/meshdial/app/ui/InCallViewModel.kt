package com.meshdial.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meshdial.app.telecom.CallStateManager
import com.meshdial.app.telecom.CallUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * ViewModel for `InCallActivity`. Pure delegate over [CallStateManager]:
 * the call object lives in the manager (survives activity recreation),
 * this class only adds the short DTMF tone pulse logic.
 */
class InCallViewModel(
    private val callStateManager: CallStateManager
) : ViewModel() {

    val uiState: StateFlow<CallUiState?> = callStateManager.uiState
    val isMuted: StateFlow<Boolean> = callStateManager.isMuted
    val isSpeakerphone: StateFlow<Boolean> = callStateManager.isSpeakerphone

    fun answer() = callStateManager.answer()

    fun rejectOrDisconnect() = callStateManager.rejectOrDisconnect()

    fun toggleMute() {
        callStateManager.setMuted(!callStateManager.isMuted.value)
    }

    fun toggleSpeakerphone() {
        callStateManager.setSpeakerphone(!callStateManager.isSpeakerphone.value)
    }

    /** Plays a DTMF digit for ~180 ms, matching classic dialer behaviour. */
    fun pressDtmf(digit: Char) {
        viewModelScope.launch {
            callStateManager.playDtmfTone(digit)
            delay(DTMF_TONE_MS)
            callStateManager.stopDtmfTone()
        }
    }

    companion object {
        private const val DTMF_TONE_MS = 180L
    }
}
