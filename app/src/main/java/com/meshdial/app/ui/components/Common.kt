package com.meshdial.app.ui.components

import android.Manifest
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meshdial.app.domain.model.SyncAccount
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Round avatar with the initials of [name]; no bitmap decoding involved. */
@Composable
fun AvatarCircle(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp
) {
    val initials = name.trim()
        .split(Regex("\\s+"))
        .filter { it.isNotEmpty() }
        .take(2)
        .joinToString("") { it.first().uppercaseChar() }
        .ifEmpty { "?" }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initials,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            fontSize = (size.value / 2.6f).sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
    }
}

/** Centered placeholder for empty lists (no calls, no contacts, ...). */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(56.dp)
        )
        Spacer(modifier = Modifier.size(16.dp))
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.size(8.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

/** One selectable mail account row (used by onboarding and settings). */
@Composable
fun AccountRow(
    account: SyncAccount,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(modifier = Modifier.width(8.dp))
        Column {
            Text(text = account.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = accountTypeLabel(account.type),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

fun accountTypeLabel(type: String): String = when (type) {
    SyncAccount.TYPE_GOOGLE -> "Google-аккаунт"
    "com.android.exchange" -> "Exchange-аккаунт"
    "com.microsoft.worksaccount" -> "Microsoft-аккаунт"
    else -> type
}

/** Human-readable Russian label for a runtime permission. */
fun permissionLabel(permission: String): String = when (permission) {
    Manifest.permission.READ_CONTACTS -> "Контакты — чтение"
    Manifest.permission.WRITE_CONTACTS -> "Контакты — запись"
    Manifest.permission.GET_ACCOUNTS -> "Аккаунты на устройстве"
    Manifest.permission.READ_CALL_LOG -> "Журнал вызовов — чтение"
    Manifest.permission.WRITE_CALL_LOG -> "Журнал вызовов — запись"
    Manifest.permission.CALL_PHONE -> "Совершение звонков"
    Manifest.permission.READ_PHONE_STATE -> "Состояние телефона"
    Manifest.permission.POST_NOTIFICATIONS -> "Уведомления о звонках"
    else -> permission.substringAfterLast('.')
}

fun phoneTypeLabel(type: Int): String = when (type) {
    Phone.TYPE_MOBILE -> "Мобильный"
    Phone.TYPE_HOME -> "Домашний"
    Phone.TYPE_WORK -> "Рабочий"
    Phone.TYPE_FAX_HOME, Phone.TYPE_FAX_WORK -> "Факс"
    Phone.TYPE_OTHER -> "Другой"
    else -> "Телефон"
}

/** `14 ноя, 12:30` — compact call-log timestamp. */
fun formatCallDate(millis: Long): String =
    SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(millis))

/** Seconds -> `mm:ss` (or `h:mm:ss` for long calls). */
fun formatDuration(totalSeconds: Long): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val hours = safe / 3600
    val minutes = (safe % 3600) / 60
    val seconds = safe % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

val TransparentWhite: Color = Color.White
