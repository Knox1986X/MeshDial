package com.meshdial.app.ui.screens

import android.app.role.RoleManager
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meshdial.app.telecom.DialerRequirements
import com.meshdial.app.ui.MainTab
import com.meshdial.app.ui.MainViewModel

/**
 * Root composable of `MainActivity`.
 *
 * Routing is a tiny explicit state machine (no navigation library — it
 * keeps the APK and startup cost down on the target device):
 * contact editor > dialpad > onboarding > tabbed main screen.
 *
 * This layer owns the Activity-bound launchers (permissions, dialer-role
 * request, system settings); the ViewModel only consumes their results.
 */
@Composable
fun MainApp(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.onPermissionsResult()
    }

    val dialerRoleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.onDialerRoleResult()
    }

    fun requestPermissions() {
        permissionLauncher.launch(DialerRequirements.runtimePermissions().toTypedArray())
    }

    fun requestDialerRole() {
        val roleManager = context.getSystemService(RoleManager::class.java)
        if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_DIALER)) {
            dialerRoleLauncher.launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER))
        } else {
            viewModel.showMessage("Роль звонка недоступна на этом устройстве")
        }
    }

    fun openBatterySettings() {
        try {
            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        } catch (e: Exception) {
            viewModel.showMessage("Не удалось открыть настройки батареи")
        }
    }

    fun openSystemSettings() {
        try {
            context.startActivity(Intent(Settings.ACTION_SETTINGS))
        } catch (e: Exception) {
            viewModel.showMessage("Не удалось открыть настройки системы")
        }
    }

    // One-shot snackbar messages from the ViewModel.
    LaunchedEffect(state.message) {
        val message = state.message
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            viewModel.clearMessage()
        }
    }

    // Re-read system state (role/permissions/accounts) whenever we return
    // to the foreground — e.g. after the user flips a system toggle.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshAll()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    when {
        state.showEditor -> {
            Box(modifier = Modifier.fillMaxSize()) {
                ContactEditorScreen(
                    state = state,
                    onSave = viewModel::saveContact,
                    onBack = viewModel::closeEditor
                )
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }

        state.showDialpad -> {
            Box(modifier = Modifier.fillMaxSize()) {
                DialpadScreen(
                    state = state,
                    onAppendDigit = viewModel::appendDialpadDigit,
                    onBackspace = viewModel::backspaceDialpad,
                    onCall = viewModel::callNumber,
                    onAddToContacts = { number ->
                        viewModel.openCreateContact(initialPhone = number)
                    },
                    onClose = viewModel::closeDialpad
                )
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }

        !state.onboardingCompleted -> {
            OnboardingScreen(
                state = state,
                onRequestDialerRole = ::requestDialerRole,
                onRequestPermissions = ::requestPermissions,
                onOpenBatterySettings = ::openBatterySettings,
                onOpenSystemSettings = ::openSystemSettings,
                onRefreshAccounts = viewModel::refreshSystemState,
                onSelectAccount = viewModel::selectAccount,
                onComplete = viewModel::completeOnboarding
            )
        }

        else -> {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    NavigationBar {
                        NavigationBarItem(
                            selected = state.currentTab == MainTab.RECENTS,
                            onClick = { viewModel.selectTab(MainTab.RECENTS) },
                            icon = {
                                Icon(
                                    imageVector = Icons.Filled.History,
                                    contentDescription = "Журнал"
                                )
                            },
                            label = { Text("Журнал") }
                        )
                        NavigationBarItem(
                            selected = state.currentTab == MainTab.CONTACTS,
                            onClick = { viewModel.selectTab(MainTab.CONTACTS) },
                            icon = {
                                Icon(
                                    imageVector = Icons.Filled.People,
                                    contentDescription = "Контакты"
                                )
                            },
                            label = { Text("Контакты") }
                        )
                        NavigationBarItem(
                            selected = state.currentTab == MainTab.SETTINGS,
                            onClick = { viewModel.selectTab(MainTab.SETTINGS) },
                            icon = {
                                Icon(
                                    imageVector = Icons.Filled.Settings,
                                    contentDescription = "Настройки"
                                )
                            },
                            label = { Text("Настройки") }
                        )
                    }
                },
                floatingActionButton = {
                    FloatingActionButton(onClick = { viewModel.openDialpad() }) {
                        Icon(
                            imageVector = Icons.Filled.Dialpad,
                            contentDescription = "Открыть набор номера"
                        )
                    }
                }
            ) { padding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                ) {
                    when (state.currentTab) {
                        MainTab.RECENTS -> RecentsScreen(
                            state = state,
                            onCall = viewModel::callNumber,
                            onDelete = viewModel::deleteCallLogEntry,
                            onRequestPermissions = ::requestPermissions
                        )
                        MainTab.CONTACTS -> ContactsScreen(
                            state = state,
                            onContactClick = viewModel::selectContact,
                            onAddContact = { viewModel.openCreateContact() },
                            onRequestPermissions = ::requestPermissions
                        )
                        MainTab.SETTINGS -> SettingsScreen(
                            state = state,
                            onSelectAccount = viewModel::selectAccount,
                            onRequestDialerRole = ::requestDialerRole,
                            onRequestPermissions = ::requestPermissions,
                            onOpenBatterySettings = ::openBatterySettings,
                            onSyncNow = { viewModel.syncNow(showMessage = true) },
                            onAutoSyncChanged = viewModel::setAutoSyncEnabled
                        )
                    }
                }
            }

            state.selectedContact?.let { contact ->
                ContactDetailDialog(
                    contact = contact,
                    onDismiss = { viewModel.selectContact(null) },
                    onCall = viewModel::callNumber,
                    onEdit = viewModel::openEditContact,
                    onDelete = viewModel::deleteContact
                )
            }
        }
    }
}
