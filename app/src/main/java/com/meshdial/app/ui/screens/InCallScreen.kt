package com.meshdial.app.ui.screens

import android.telecom.Call
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meshdial.app.telecom.CallUiState
import com.meshdial.app.ui.InCallViewModel
import com.meshdial.app.ui.components.AvatarCircle
import com.meshdial.app.ui.components.formatDuration
import kotlinx.coroutines.delay

private val InCallBackground = Color(0xFF101418)
private val InCallSurface = Color(0xFF232A31)
private val InCallGreen = Color(0xFF2E7D32)
private val InCallRed = Color(0xFFC62828)

private val DTMF_KEYS = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#")

/**
 * In-call screen: caller identity, live call timer, answer/end controls,
 * mute + speakerphone toggles and an expandable DTMF keypad.
 *
 * The activity finishes itself once the call is gone (but not during the
 * brief window between launch and the service publishing the call).
 */
@Composable
fun InCallScreen(
    viewModel: InCallViewModel,
    onFinish: () -> Unit
) {
    val callState by viewModel.uiState.collectAsStateWithLifecycle()
    val isMuted by viewModel.isMuted.collectAsStateWithLifecycle()
    val isSpeakerphone by viewModel.isSpeakerphone.collectAsStateWithLifecycle()

    var hadCall by remember { mutableStateOf(false) }
    var showDtmf by remember { mutableStateOf(false) }

    LaunchedEffect(callState) {
        if (callState != null) {
            hadCall = true
        } else if (hadCall) {
            onFinish()
        }
    }
    // Launched with no call at all (e.g. stale notification tap): bail out.
    LaunchedEffect(Unit) {
        delay(800)
        if (viewModel.uiState.value == null) {
            onFinish()
        }
    }

    // Tick the duration label while connected. NOTE: this remember/effect
    // pair must stay ABOVE the null-call early return below — Compose
    // positional memoization requires a stable call order across
    // recompositions (null call -> ringing call).
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(callState?.connectTimeMillis) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(250)
        }
    }

    val call = callState
    if (call == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(InCallBackground)
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(InCallBackground)
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(24.dp))

        AvatarCircle(name = call.displayTitle, size = 96.dp)

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = call.displayTitle,
            fontSize = 28.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            textAlign = TextAlign.Center,
            maxLines = 2
        )
        if (call.number.isNotBlank() && call.number != call.displayTitle) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = call.number,
                fontSize = 18.sp,
                color = Color(0xFFB0BEC5),
                textAlign = TextAlign.Center
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = statusText(call, nowMillis),
            fontSize = 18.sp,
            color = Color(0xFFB0BEC5),
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.weight(1f))

        if (showDtmf) {
            DtmfPad(onDigit = viewModel::pressDtmf)
            Spacer(modifier = Modifier.height(20.dp))
        }

        if (call.isRinging) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CallControlButton(
                    icon = Icons.Filled.CallEnd,
                    label = "Отклонить",
                    containerColor = InCallRed,
                    onClick = viewModel::rejectOrDisconnect
                )
                CallControlButton(
                    icon = Icons.Filled.Call,
                    label = "Ответить",
                    containerColor = InCallGreen,
                    onClick = viewModel::answer
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CallControlButton(
                    icon = if (isMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                    label = "Микрофон",
                    containerColor = if (isMuted) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        InCallSurface
                    },
                    onClick = viewModel::toggleMute
                )
                CallControlButton(
                    icon = if (isSpeakerphone) Icons.Filled.VolumeUp else Icons.Filled.VolumeOff,
                    label = "Динамик",
                    containerColor = if (isSpeakerphone) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        InCallSurface
                    },
                    onClick = viewModel::toggleSpeakerphone
                )
                CallControlButton(
                    icon = Icons.Filled.CallEnd,
                    label = "Завершить",
                    containerColor = InCallRed,
                    onClick = viewModel::rejectOrDisconnect
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        TextButton(onClick = { showDtmf = !showDtmf }) {
            Icon(
                imageVector = Icons.Filled.Dialpad,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.size(8.dp))
            Text(text = "Клавиши", color = Color.White, fontSize = 16.sp)
        }
    }
}

private fun statusText(call: CallUiState, nowMillis: Long): String {
    return when {
        call.isRinging -> if (call.isIncoming) "Входящий звонок…" else "Исходящий звонок…"
        call.state == Call.STATE_DIALING -> "Набор номера…"
        call.state == Call.STATE_CONNECTING -> "Соединение…"
        call.state == Call.STATE_HOLDING -> "Звонок на удержании"
        call.connectTimeMillis > 0L -> {
            val elapsedSeconds = ((nowMillis - call.connectTimeMillis) / 1000L).coerceAtLeast(0)
            formatDuration(elapsedSeconds)
        }
        else -> "Звонок…"
    }
}

@Composable
private fun CallControlButton(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FilledIconButton(
            onClick = onClick,
            modifier = Modifier.size(72.dp),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = containerColor,
                contentColor = Color.White
            )
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(32.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(text = label, color = Color.White, fontSize = 14.sp)
    }
}

@Composable
private fun DtmfPad(onDigit: (Char) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        DTMF_KEYS.chunked(3).forEach { rowKeys ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                rowKeys.forEach { digit ->
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(InCallSurface)
                            .clickable { onDigit(digit.first()) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = digit,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}
