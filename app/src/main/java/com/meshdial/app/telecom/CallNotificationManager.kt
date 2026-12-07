package com.meshdial.app.telecom

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import com.meshdial.app.InCallActivity
import com.meshdial.app.R

/**
 * Heads-up / ongoing notification for the ongoing call.
 *
 * For incoming calls the notification carries a `fullScreenIntent`, which
 * is the sanctioned way for a dialer to wake the screen and show
 * `InCallActivity` over the lock screen. For established calls the same
 * notification (without the full-screen intent) keeps the call visible
 * and tappable while the user is in other apps.
 */
class CallNotificationManager(context: Context) {

    private val appContext: Context = context.applicationContext
    private val notificationManager: NotificationManager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun ensureChannels() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Звонки",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Входящие и активные звонки MeshDial"
            setSound(null, null) // The ringtone itself is played by Telecom.
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 400, 200, 400)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
        }
        try {
            notificationManager.createNotificationChannel(channel)
        } catch (e: Exception) {
            Log.e(TAG, "createNotificationChannel failed (non-fatal)", e)
        }
    }

    fun showCallNotification(state: CallUiState) {
        ensureChannels()
        val intent = Intent(appContext, InCallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            appContext,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusText = when {
            state.isRinging -> "Входящий звонок…"
            state.isActive -> "Звонок активен"
            state.isIncoming -> "Входящий звонок…"
            else -> "Исходящий звонок…"
        }

        val builder = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle(state.displayTitle)
            .setContentText(statusText)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)

        if (state.isRinging) {
            builder.setFullScreenIntent(pendingIntent, true)
        }

        try {
            notificationManager.notify(NOTIFICATION_ID, builder.build())
        } catch (e: Exception) {
            // POST_NOTIFICATIONS not granted (Android 13+): the in-call UI
            // launched from the service still covers the ringing case.
        }
    }

    fun cancel() {
        notificationManager.cancel(NOTIFICATION_ID)
    }

    companion object {
        private const val TAG = "MeshDialNotifier"
        const val CHANNEL_ID = "incoming_calls"
        private const val NOTIFICATION_ID = 1001
        private const val REQUEST_CODE = 42
    }
}
