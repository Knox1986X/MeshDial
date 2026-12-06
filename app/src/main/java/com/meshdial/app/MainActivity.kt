package com.meshdial.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import com.meshdial.app.ui.MainViewModel
import com.meshdial.app.ui.screens.MainApp
import com.meshdial.app.ui.theme.MeshDialTheme
import org.koin.core.context.GlobalContext

/**
 * Main (dialer) activity. Registered for `ACTION_DIAL`/`ACTION_VIEW`
 * with the `tel:` scheme plus `MAIN/LAUNCHER`, which together with the
 * `InCallService` qualifies MeshDial for `RoleManager.ROLE_DIALER`.
 *
 * External `tel:` intents open the dialpad pre-filled with the number.
 * Dependencies come from the Koin graph started in [MeshDialApp].
 */
class MainActivity : ComponentActivity() {

    private lateinit var viewModel: MainViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val koin = GlobalContext.get()
        val factory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                @Suppress("UNCHECKED_CAST")
                return MainViewModel(
                    appContext = applicationContext,
                    contactsRepository = koin.get(),
                    callLogRepository = koin.get(),
                    accountsRepository = koin.get(),
                    preferences = koin.get(),
                    cloudSyncDataSource = koin.get()
                ) as T
            }
        }
        viewModel = ViewModelProvider(this, factory)[MainViewModel::class.java]

        handleDialIntent(intent)

        setContent {
            MeshDialTheme {
                MainApp(viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDialIntent(intent)
    }

    private fun handleDialIntent(intent: Intent?) {
        if (intent == null) return
        val isDialIntent = intent.action == Intent.ACTION_DIAL ||
            intent.action == Intent.ACTION_VIEW
        if (!isDialIntent) return

        val data = intent.data ?: return
        if (data.scheme != "tel") return

        // schemeSpecificPart drops the "tel:" prefix; strip any parameters
        // (";ext=…") the caller may have appended.
        val number = data.schemeSpecificPart
            ?.substringBefore(';')
            ?.trim()
            .orEmpty()
        if (number.isNotEmpty()) {
            viewModel.onExternalDialNumber(number)
        }
    }
}
