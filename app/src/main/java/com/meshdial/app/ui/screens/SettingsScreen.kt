package com.meshdial.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.meshdial.app.domain.model.SyncAccount
import com.meshdial.app.ui.MainUiState
import com.meshdial.app.ui.components.AccountRow
import com.meshdial.app.ui.components.permissionLabel

/**
 * «Настройки синхронизации» tab: the bound mail account, dialer role,
 * permissions, HiOS battery exemption and manual/periodic sync controls.
 */
@Composable
fun SettingsScreen(
    state: MainUiState,
    onSelectAccount: (SyncAccount) -> Unit,
    onRequestDialerRole: () -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onSyncNow: () -> Unit,
    onAutoSyncChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            SettingsCard(title = "Аккаунт синхронизации") {
                Text(
                    text = "Все контакты MeshDial хранятся и создаются только " +
                        "в этом почтовом аккаунте. Изменения сразу уходят в почту " +
                        "через системную синхронизацию Android.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (state.accounts.isEmpty()) {
                    Text(
                        text = "Аккаунты не найдены. Добавьте почтовый аккаунт " +
                            "в настройках системы или выдайте разрешение «Аккаунты».",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    state.accounts.forEach { account ->
                        AccountRow(
                            account = account,
                            selected = state.selectedAccount == account,
                            onClick = { onSelectAccount(account) }
                        )
                    }
                }
                state.selectedAccount?.let { account ->
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Выбран: ${account.name}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            SettingsCard(title = "Звонилка по умолчанию") {
                Text(
                    text = if (state.isDefaultDialer) {
                        "MeshDial уже назначен телефоном по умолчанию."
                    } else {
                        "MeshDial не является звонилкой по умолчанию: " +
                            "входящие звонки будет обрабатывать другое приложение."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!state.isDefaultDialer) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(onClick = onRequestDialerRole, modifier = Modifier.fillMaxWidth()) {
                        Text("Сделать звонилкой по умолчанию")
                    }
                }
            }
        }

        item {
            SettingsCard(title = "Разрешения") {
                if (state.missingPermissions.isEmpty()) {
                    Text(
                        text = "Все нужные разрешения выданы.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    state.missingPermissions.forEach { permission ->
                        Text(
                            text = "• ${permissionLabel(permission)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(onClick = onRequestPermissions, modifier = Modifier.fillMaxWidth()) {
                        Text("Выдать разрешения")
                    }
                }
            }
        }

        item {
            SettingsCard(title = "Батарея (HiOS)") {
                Text(
                    text = if (state.batteryOptimizationDisabled) {
                        "Оптимизация батареи отключена: MeshDial не будет " +
                            "убит в фоне, входящие звонки дойдут вовремя."
                    } else {
                        "Оптимизация батареи включена. HiOS может убивать " +
                            "MeshDial в фоне — отключите ограничение."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!state.batteryOptimizationDisabled) {
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onOpenBatterySettings,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Открыть настройки батареи")
                    }
                }
            }
        }

        item {
            SettingsCard(title = "Синхронизация") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Автосинхронизация",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = "Каждые 4 часа при наличии сети",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.autoSyncEnabled,
                        onCheckedChange = onAutoSyncChanged
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onSyncNow,
                    enabled = state.selectedAccount != null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Синхронизировать сейчас")
                }
            }
        }

        item {
            SettingsCard(title = "О приложении") {
                Text(
                    text = "MeshDial 1.0.0",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Лёгкая звонилка для бюджетных смартфонов: контакты " +
                        "живут только в почтовом аккаунте, звонки — через " +
                        "системный Telecom API.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(8.dp))
            content()
        }
    }
}
