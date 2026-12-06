package com.meshdial.app.ui.screens

import android.Manifest
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallMade
import androidx.compose.material.icons.filled.CallMissed
import androidx.compose.material.icons.filled.CallReceived
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Voicemail
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.meshdial.app.domain.model.CallLogEntry
import com.meshdial.app.domain.model.CallType
import com.meshdial.app.ui.MainUiState
import com.meshdial.app.ui.components.EmptyState
import com.meshdial.app.ui.components.formatCallDate
import com.meshdial.app.ui.components.formatDuration

/** Call-log tab: newest first, tap a row to call the number back. */
@Composable
fun RecentsScreen(
    state: MainUiState,
    onCall: (String) -> Unit,
    onDelete: (CallLogEntry) -> Unit,
    onRequestPermissions: () -> Unit,
    modifier: Modifier = Modifier
) {
    val needsCallLogPermission =
        state.missingPermissions.contains(Manifest.permission.READ_CALL_LOG)

    if (state.callLog.isEmpty()) {
        Column(modifier = modifier.fillMaxSize()) {
            EmptyState(
                icon = Icons.Filled.History,
                title = "Журнал пуст",
                subtitle = if (needsCallLogPermission) {
                    "Выдайте разрешение на чтение журнала вызовов, чтобы здесь отображалась история звонков."
                } else {
                    "Здесь появятся ваши входящие, исходящие и пропущенные звонки."
                },
                modifier = Modifier.weight(1f)
            )
            if (needsCallLogPermission) {
                Button(
                    onClick = onRequestPermissions,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text("Разрешить доступ к журналу")
                }
            }
        }
        return
    }

    LazyColumn(modifier = modifier.fillMaxSize()) {
        items(state.callLog, key = { it.id }) { entry ->
            RecentsRow(
                entry = entry,
                onCall = { onCall(entry.number) },
                onDelete = { onDelete(entry) }
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
        }
    }
}

@Composable
private fun RecentsRow(
    entry: CallLogEntry,
    onCall: () -> Unit,
    onDelete: () -> Unit
) {
    val (icon, tint) = callTypeIcon(entry.type)
    val titleColor = if (entry.isMissed) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCall() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.displayTitle,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (entry.isMissed) FontWeight.Bold else FontWeight.Normal,
                color = titleColor,
                maxLines = 1
            )
            val durationPart = if (entry.durationSeconds > 0) {
                " · ${formatDuration(entry.durationSeconds)}"
            } else {
                ""
            }
            Text(
                text = "${formatCallDate(entry.dateMillis)}$durationPart",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onCall) {
            Icon(
                imageVector = Icons.Filled.Call,
                contentDescription = "Позвонить",
                tint = MaterialTheme.colorScheme.primary
            )
        }
        IconButton(onClick = onDelete) {
            Icon(
                imageVector = Icons.Filled.Delete,
                contentDescription = "Удалить запись",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun callTypeIcon(type: CallType): Pair<ImageVector, androidx.compose.ui.graphics.Color> =
    when (type) {
        CallType.INCOMING -> Icons.Filled.CallReceived to MaterialTheme.colorScheme.primary
        CallType.OUTGOING -> Icons.Filled.CallMade to MaterialTheme.colorScheme.onSurfaceVariant
        CallType.MISSED, CallType.REJECTED ->
            Icons.Filled.CallMissed to MaterialTheme.colorScheme.error
        CallType.VOICEMAIL -> Icons.Filled.Voicemail to MaterialTheme.colorScheme.secondary
        CallType.UNKNOWN -> Icons.Filled.Phone to MaterialTheme.colorScheme.onSurfaceVariant
    }
