package com.meshdial.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
 * First-run setup, tuned for HiOS (Tecno):
 *  1. default-dialer role,
 *  2. runtime permissions,
 *  3. battery-optimisation exemption (HiOS kills background apps hard),
 *  4. the mail account that will own all contacts.
 */
@Composable
fun OnboardingScreen(
    state: MainUiState,
    onRequestDialerRole: () -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    onRefreshAccounts: () -> Unit,
    onSelectAccount: (SyncAccount) -> Unit,
    onComplete: () -> Unit
) {
    if (state.isLoading) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            CircularProgressIndicator()
        }
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Настройка MeshDial",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Лёгкий телефон и контакты. Контакты MeshDial хранятся " +
                        "только в выбранном почтовом аккаунте и синхронизируются " +
                        "с почтой — локальных копий на телефоне не создаётся.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            SetupStepCard(
                title = "1. Звонилка по умолчанию",
                done = state.isDefaultDialer,
                description = "Чтобы MeshDial принимал и совершал звонки, " +
                    "система должна назначить его телефоном по умолчанию."
            ) {
                if (!state.isDefaultDialer) {
                    Button(onClick = onRequestDialerRole, modifier = Modifier.fillMaxWidth()) {
                        Text("Сделать звонилкой по умолчанию")
                    }
                }
            }
        }

        item {
            SetupStepCard(
                title = "2. Разрешения",
                done = state.hasAllRuntimePermissions,
                description = "Контакты, журнал вызовов, совершение звонков " +
                    "и уведомления о входящих."
            ) {
                if (state.missingPermissions.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        state.missingPermissions.forEach { permission ->
                            Text(
                                text = "• ${permissionLabel(permission)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(onClick = onRequestPermissions, modifier = Modifier.fillMaxWidth()) {
                        Text("Разрешить доступ")
                    }
                }
            }
        }

        item {
            SetupStepCard(
                title = "3. Батарея (важно для HiOS)",
                done = state.batteryOptimizationDisabled,
                description = "Оболочка HiOS агрессивно убивает приложения " +
                    "в фоне. Отключите оптимизацию батареи для MeshDial, " +
                    "иначе входящие звонки могут не доходить."
            ) {
                if (!state.batteryOptimizationDisabled) {
                    Button(onClick = onOpenBatterySettings, modifier = Modifier.fillMaxWidth()) {
                        Text("Отключить оптимизацию батареи")
                    }
                }
            }
        }

        item {
            SetupStepCard(
                title = "4. Аккаунт синхронизации",
                done = state.selectedAccount != null,
                description = "Выберите почтовый аккаунт: все контакты будут " +
                    "создаваться и храниться только в нём."
            ) {
                if (state.accounts.isEmpty()) {
                    Text(
                        text = "Почтовые аккаунты не найдены. Добавьте Google-аккаунт " +
                            "в настройках системы, затем вернитесь и нажмите «Обновить».",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onOpenSystemSettings,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Настройки системы")
                        }
                        OutlinedButton(
                            onClick = onRefreshAccounts,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Обновить")
                        }
                    }
                } else {
                    state.accounts.forEach { account ->
                        AccountRow(
                            account = account,
                            selected = state.selectedAccount == account,
                            onClick = { onSelectAccount(account) }
                        )
                    }
                }
            }
        }

        item {
            Button(
                onClick = onComplete,
                enabled = state.selectedAccount != null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Начать работу")
            }
            if (state.selectedAccount == null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Сначала выберите аккаунт синхронизации.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SetupStepCard(
    title: String,
    done: Boolean,
    description: String,
    content: @Composable () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (done) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                    contentDescription = null,
                    tint = if (done) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}
