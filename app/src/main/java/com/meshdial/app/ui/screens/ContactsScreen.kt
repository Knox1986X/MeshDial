package com.meshdial.app.ui.screens

import android.Manifest
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.meshdial.app.domain.model.Contact
import com.meshdial.app.domain.model.PhoneNumberNormalizer
import com.meshdial.app.ui.MainUiState
import com.meshdial.app.ui.components.AvatarCircle
import com.meshdial.app.ui.components.EmptyState
import com.meshdial.app.ui.components.phoneTypeLabel

/**
 * Contacts tab. The list is already filtered by the repository to the
 * selected mail account; the local search narrows it by name or by digits
 * contained in any phone number.
 */
@Composable
fun ContactsScreen(
    state: MainUiState,
    onContactClick: (Contact) -> Unit,
    onAddContact: () -> Unit,
    onRequestPermissions: () -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    val queryDigits = remember(query) { PhoneNumberNormalizer.normalize(query) }

    val filtered = remember(state.contacts, query, queryDigits) {
        if (query.isBlank()) {
            state.contacts
        } else {
            state.contacts.filter { contact ->
                contact.displayName.contains(query, ignoreCase = true) ||
                    contact.phones.any { phone ->
                        PhoneNumberNormalizer.matchesDigits(phone.number, queryDigits)
                    } ||
                    contact.emails.any { it.contains(query, ignoreCase = true) }
            }
        }
    }

    val needsContactsPermission =
        state.missingPermissions.contains(Manifest.permission.READ_CONTACTS)

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Поиск по имени или номеру") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = "Поиск"
                    )
                },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            IconButton(onClick = onAddContact) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "Новый контакт",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        if (filtered.isEmpty()) {
            Column(modifier = Modifier.weight(1f)) {
                EmptyState(
                    icon = Icons.Filled.People,
                    title = if (state.contacts.isEmpty()) "Контактов нет" else "Ничего не найдено",
                    subtitle = when {
                        needsContactsPermission ->
                            "Выдайте разрешение на доступ к контактам."
                        state.contacts.isEmpty() && state.selectedAccount != null ->
                            "В аккаунте ${state.selectedAccount.name} пока нет контактов. " +
                                "Нажмите «+», чтобы создать первый."
                        state.contacts.isEmpty() ->
                            "Выберите аккаунт синхронизации в настройках."
                        else ->
                            "Попробуйте другой запрос."
                    }
                )
                if (needsContactsPermission) {
                    Button(
                        onClick = onRequestPermissions,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text("Разрешить доступ к контактам")
                    }
                }
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(filtered, key = { it.rawContactId }) { contact ->
                    ContactRow(
                        contact = contact,
                        onClick = { onContactClick(contact) }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                }
            }
        }
    }
}

@Composable
private fun ContactRow(contact: Contact, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AvatarCircle(name = contact.displayName)
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = contact.displayName,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1
            )
            val phoneText = contact.phones.firstOrNull()?.number
            if (!phoneText.isNullOrBlank()) {
                Text(
                    text = phoneText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

/** Contact card dialog: call any number, edit, or delete the contact. */
@Composable
fun ContactDetailDialog(
    contact: Contact,
    onDismiss: () -> Unit,
    onCall: (String) -> Unit,
    onEdit: (Contact) -> Unit,
    onDelete: (Contact) -> Unit
) {
    var confirmDelete by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = contact.displayName) },
        text = {
            Column {
                contact.phones.forEach { phone ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onCall(phone.number) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = phone.number,
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = phoneTypeLabel(phone.type),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.Filled.Call,
                            contentDescription = "Позвонить",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (contact.phones.isEmpty()) {
                    Text(
                        text = "Номер телефона не указан",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                contact.emails.firstOrNull()?.let { email ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = email,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                contact.accountName?.let { accountName ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Аккаунт: $accountName",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onEdit(contact) }) {
                Text("Изменить")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { confirmDelete = true }) {
                    Text(
                        text = "Удалить",
                        color = MaterialTheme.colorScheme.error
                    )
                }
                TextButton(onClick = onDismiss) {
                    Text("Закрыть")
                }
            }
        }
    )

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Удалить контакт?") },
            text = {
                Text(
                    "«${contact.displayName}» будет удалён из аккаунта " +
                        "${contact.accountName ?: ""} и из почты после синхронизации."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete(contact)
                    }
                ) {
                    Text(
                        text = "Удалить",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Отмена")
                }
            }
        )
    }
}
