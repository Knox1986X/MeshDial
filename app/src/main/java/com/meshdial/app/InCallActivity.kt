package com.meshdial.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import com.meshdial.app.telecom.CallStateManager
import com.meshdial.app.ui.InCallViewModel
import com.meshdial.app.ui.screens.InCallScreen
import com.meshdial.app.ui.theme.MeshDialTheme
import org.koin.core.context.GlobalContext

/**
 * Full-screen in-call UI, launched by `MeshDialInCallService` and by the
 * incoming-call notification's full-screen intent. Declared with
 * `showWhenLocked`/`turnScreenOn` (manifest + below) so it appears over
 * the lock screen for ringing calls.
 *
 * Finishes itself when the call ends (observed in [InCallScreen]).
 */
class InCallActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Min SDK is 29, so these API-27 calls are always available.
        setShowWhenLocked(true)
        setTurnScreenOn(true)

        val callStateManager: CallStateManager = GlobalContext.get().get()
        val factory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                @Suppress("UNCHECKED_CAST")
                return InCallViewModel(callStateManager) as T
            }
        }
        val viewModel = ViewModelProvider(this, factory)[InCallViewModel::class.java]

        setContent {
            MeshDialTheme {
                InCallScreen(
                    viewModel = viewModel,
                    onFinish = { finish() }
                )
            }
        }
    }
}
