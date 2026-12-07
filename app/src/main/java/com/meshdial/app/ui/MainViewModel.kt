package com.meshdial.app.ui

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meshdial.app.data.preferences.UserPreferences
import com.meshdial.app.domain.model.CallLogEntry
import com.meshdial.app.domain.model.Contact
import com.meshdial.app.domain.model.SyncAccount
import com.meshdial.app.domain.repository.AccountsRepository
import com.meshdial.app.domain.repository.CallLogRepository
import com.meshdial.app.domain.repository.CloudSyncDataSource
import com.meshdial.app.domain.repository.ContactsRepository
import com.meshdial.app.telecom.CallLauncher
import com.meshdial.app.telecom.DialerRequirements
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class MainTab {
    RECENTS,
    CONTACTS,
    SETTINGS
}

/** Single immutable UI state for `MainActivity` (unidirectional data flow). */
data class MainUiState(
    val isLoading: Boolean = true,
    val onboardingCompleted: Boolean = false,
    val isDefaultDialer: Boolean = false,
    val missingPermissions: List<String> = emptyList(),
    val batteryOptimizationDisabled: Boolean = false,
    val accounts: List<SyncAccount> = emptyList(),
    val selectedAccount: SyncAccount? = null,
    val autoSyncEnabled: Boolean = true,
    val contacts: List<Contact> = emptyList(),
    val callLog: List<CallLogEntry> = emptyList(),
    val currentTab: MainTab = MainTab.RECENTS,
    val showDialpad: Boolean = false,
    val dialpadNumber: String = "",
    val showEditor: Boolean = false,
    val editingContact: Contact? = null,
    val editorInitialPhone: String = "",
    val selectedContact: Contact? = null,
    val message: String? = null
) {
    val hasAllRuntimePermissions: Boolean
        get() = missingPermissions.isEmpty()
}

/**
 * ViewModel for the main (non-call) surface of MeshDial: onboarding,
 * recents, contacts, dialpad, contact editor and sync settings.
 *
 * All system interactions that need an Activity (role request, permission
 * dialogs, settings screens) are launched from the UI layer; this class
 * only re-reads the resulting system state and republishes it.
 */
class MainViewModel(
    private val appContext: Context,
    private val contactsRepository: ContactsRepository,
    private val callLogRepository: CallLogRepository,
    private val accountsRepository: AccountsRepository,
    private val preferences: UserPreferences,
    private val cloudSyncDataSource: CloudSyncDataSource
) : ViewModel() {

    private companion object {
        const val TAG = "MeshDialVM"
    }

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        contactsRepository.observeIn(viewModelScope)
        viewModelScope.launch {
            contactsRepository.contacts.collect { contacts ->
                _uiState.update { it.copy(contacts = contacts) }
            }
        }
        refreshAll()
    }

    override fun onCleared() {
        contactsRepository.stopObserving()
        super.onCleared()
    }

    // ------------------------------------------------------------------
    // System state / onboarding
    // ------------------------------------------------------------------

    fun refreshAll() {
        refreshSystemState()
        refreshContacts()
        refreshCallLog()
    }

    fun refreshSystemState() {
        viewModelScope.launch(Dispatchers.IO) {
          try {
            val accounts = accountsRepository.getAvailableAccounts()
            val savedAccount = preferences.selectedAccount()
            val snapshot = MainUiState(
                isLoading = false,
                onboardingCompleted = preferences.onboardingCompleted,
                isDefaultDialer = DialerRequirements.isDefaultDialer(appContext),
                missingPermissions = DialerRequirements.missingRuntimePermissions(appContext),
                batteryOptimizationDisabled =
                DialerRequirements.isIgnoringBatteryOptimizations(appContext),
                accounts = accounts,
                selectedAccount = savedAccount,
                autoSyncEnabled = preferences.autoSyncEnabled
            )
            _uiState.update { current ->
                current.copy(
                    isLoading = false,
                    onboardingCompleted = snapshot.onboardingCompleted,
                    isDefaultDialer = snapshot.isDefaultDialer,
                    missingPermissions = snapshot.missingPermissions,
                    batteryOptimizationDisabled = snapshot.batteryOptimizationDisabled,
                    accounts = snapshot.accounts,
                    // Keep an in-memory selection even if the saved account
                    // briefly disappears from AccountManager results.
                    selectedAccount = current.selectedAccount ?: savedAccount,
                    autoSyncEnabled = snapshot.autoSyncEnabled
                )
            }
          } catch (e: Exception) {
            Log.e(TAG, "refreshSystemState failed (non-fatal)", e)
            _uiState.update { it.copy(isLoading = false) }
          }
        }
    }

    /** Called after the runtime-permission dialog closes. */
    fun onPermissionsResult() {
        refreshSystemState()
        refreshContacts()
        refreshCallLog()
    }

    /** Called after the default-dialer role dialog closes. */
    fun onDialerRoleResult() {
        refreshSystemState()
    }

    fun selectAccount(account: SyncAccount) {
        preferences.saveSelectedAccount(account)
        _uiState.update { it.copy(selectedAccount = account) }
        refreshContacts()
        syncNow(showMessage = false)
    }

    fun completeOnboarding() {
        preferences.onboardingCompleted = true
        _uiState.update { it.copy(onboardingCompleted = true) }
        if (preferences.autoSyncEnabled) {
            cloudSyncDataSource.schedulePeriodicSync()
        }
        val account = _uiState.value.selectedAccount
        if (account != null) {
            viewModelScope.launch { runCatching { cloudSyncDataSource.syncNow(account) } }
        }
        refreshAll()
    }

    fun setAutoSyncEnabled(enabled: Boolean) {
        preferences.autoSyncEnabled = enabled
        _uiState.update { it.copy(autoSyncEnabled = enabled) }
        if (enabled) {
            cloudSyncDataSource.schedulePeriodicSync()
            syncNow(showMessage = false)
        } else {
            cloudSyncDataSource.cancelPeriodicSync()
        }
    }

    fun syncNow(showMessage: Boolean = true) {
        val account = _uiState.value.selectedAccount ?: preferences.selectedAccount()
        if (account == null) {
            if (showMessage) showMessage("Сначала выберите аккаунт синхронизации")
            return
        }
        viewModelScope.launch {
            runCatching { cloudSyncDataSource.syncNow(account) }
                .onSuccess {
                    if (showMessage) showMessage("Синхронизация с ${account.name} запущена")
                }
                .onFailure {
                    if (showMessage) showMessage("Не удалось запустить синхронизацию")
                }
        }
    }

    // ------------------------------------------------------------------
    // Contacts
    // ------------------------------------------------------------------

    fun refreshContacts() {
        viewModelScope.launch {
            try {
                contactsRepository.refresh()
            } catch (e: Exception) {
                Log.e(TAG, "refreshContacts failed (non-fatal)", e)
            }
        }
    }

    fun selectContact(contact: Contact?) {
        _uiState.update { it.copy(selectedContact = contact) }
    }

    fun openCreateContact(initialPhone: String = "") {
        _uiState.update {
            it.copy(
                showEditor = true,
                editingContact = null,
                editorInitialPhone = initialPhone,
                selectedContact = null
            )
        }
    }

    fun openEditContact(contact: Contact) {
        _uiState.update {
            it.copy(
                showEditor = true,
                editingContact = contact,
                editorInitialPhone = "",
                selectedContact = null
            )
        }
    }

    fun closeEditor() {
        _uiState.update {
            it.copy(showEditor = false, editingContact = null, editorInitialPhone = "")
        }
    }

    fun saveContact(displayName: String, phone: String, email: String) {
        val name = displayName.trim()
        val number = phone.trim()
        val mail = email.trim()
        if (name.isEmpty()) {
            showMessage("Укажите имя контакта")
            return
        }
        if (number.isEmpty()) {
            showMessage("Укажите номер телефона")
            return
        }
        val phones = listOf(number)
        val emails = if (mail.isEmpty()) emptyList() else listOf(mail)
        val editing = _uiState.value.editingContact

        viewModelScope.launch {
            if (editing != null) {
                contactsRepository.updateContact(editing.rawContactId, name, phones, emails)
                    .onSuccess {
                        closeEditor()
                        showMessage("Контакт обновлён")
                        refreshContacts()
                    }
                    .onFailure {
                        showMessage("Не удалось обновить контакт")
                    }
            } else {
                val account = _uiState.value.selectedAccount ?: preferences.selectedAccount()
                if (account == null) {
                    showMessage("Сначала выберите аккаунт синхронизации в настройках")
                    return@launch
                }
                contactsRepository.createContact(account, name, phones, emails)
                    .onSuccess {
                        closeEditor()
                        showMessage("Контакт сохранён в аккаунте ${account.name}")
                        refreshContacts()
                        runCatching { cloudSyncDataSource.syncNow(account) }
                    }
                    .onFailure {
                        showMessage("Не удалось сохранить контакт")
                    }
            }
        }
    }

    fun deleteContact(contact: Contact) {
        viewModelScope.launch {
            contactsRepository.deleteContact(contact.rawContactId)
                .onSuccess {
                    _uiState.update { it.copy(selectedContact = null) }
                    showMessage("Контакт удалён")
                    refreshContacts()
                }
                .onFailure {
                    showMessage("Не удалось удалить контакт")
                }
        }
    }

    // ------------------------------------------------------------------
    // Call log
    // ------------------------------------------------------------------

    fun refreshCallLog() {
        viewModelScope.launch {
            try {
                val entries = callLogRepository.getCallLog()
                _uiState.update { it.copy(callLog = entries) }
            } catch (e: Exception) {
                Log.e(TAG, "refreshCallLog failed (non-fatal)", e)
            }
        }
    }

    fun deleteCallLogEntry(entry: CallLogEntry) {
        viewModelScope.launch {
            val deleted = callLogRepository.deleteCallLogEntry(entry.id)
            if (deleted) {
                showMessage("Запись удалена")
            }
            refreshCallLog()
        }
    }

    // ------------------------------------------------------------------
    // Dialpad / calling
    // ------------------------------------------------------------------

    fun openDialpad(initialNumber: String = "") {
        _uiState.update { it.copy(showDialpad = true, dialpadNumber = initialNumber) }
    }

    fun closeDialpad() {
        _uiState.update { it.copy(showDialpad = false) }
    }

    /** Entry point for `ACTION_DIAL` / `ACTION_VIEW` tel: intents. */
    fun onExternalDialNumber(number: String) {
        _uiState.update { it.copy(showDialpad = true, dialpadNumber = number) }
    }

    fun appendDialpadDigit(digit: Char) {
        _uiState.update { it.copy(dialpadNumber = it.dialpadNumber + digit) }
    }

    fun backspaceDialpad() {
        _uiState.update { current ->
            current.copy(
                dialpadNumber = if (current.dialpadNumber.isEmpty()) {
                    current.dialpadNumber
                } else {
                    current.dialpadNumber.dropLast(1)
                }
            )
        }
    }

    fun callNumber(number: String) {
        val target = number.trim()
        if (target.isEmpty()) return
        val result = CallLauncher.placeCall(appContext, target)
        result.onSuccess {
            _uiState.update { it.copy(showDialpad = false, selectedContact = null) }
            // The entry appears in the system call log asynchronously.
            refreshCallLog()
        }.onFailure { error ->
            val message = if (error is SecurityException) {
                "Нет разрешения на звонки — выдайте его в настройках"
            } else {
                "Не удалось совершить звонок"
            }
            showMessage(message)
            refreshSystemState()
        }
    }

    // ------------------------------------------------------------------
    // Misc
    // ------------------------------------------------------------------

    fun selectTab(tab: MainTab) {
        _uiState.update { it.copy(currentTab = tab) }
        when (tab) {
            MainTab.RECENTS -> refreshCallLog()
            MainTab.CONTACTS -> refreshContacts()
            MainTab.SETTINGS -> refreshSystemState()
        }
    }

    fun showMessage(text: String) {
        _uiState.update { it.copy(message = text) }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }
}
