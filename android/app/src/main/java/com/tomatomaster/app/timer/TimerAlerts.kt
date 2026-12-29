package com.tomatomaster.app.timer

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.tomatomaster.app.MainActivity
import com.tomatomaster.app.R

object TimerAlertMessage {
    fun forType(type: TimerType): String = when (type) {
        TimerType.WORK -> "Work session complete"
        TimerType.SHORT_BREAK -> "Short break complete"
        TimerType.LONG_BREAK -> "Long break complete"
    }
}

class TimerAlerts(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val sound = Uri.parse("android.resource://${context.packageName}/${R.raw.timer_alarm}")
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Timer alerts", NotificationManager.IMPORTANCE_HIGH)
                .apply {
                    description = "Sound and heads-up alerts when a timer ends"
                    setSound(sound, attributes)
                },
        )
    }

    fun deliver(outcome: TimerOutcome) {
        ensureChannel()
        if (notificationsAllowed()) {
            val tapIntent = PendingIntent.getActivity(
                context,
                outcome.sessionId.hashCode(),
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(EXTRA_OPEN_COMPLETION, true)
                    putExtra(TimerCoordinator.EXTRA_SESSION_ID, outcome.sessionId)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(TimerAlertMessage.forType(outcome.type))
                .setContentText("Your ${outcome.type.label.lowercase()} is finished.")
                .setContentIntent(tapIntent)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .build()
            manager.notify(outcome.sessionId.hashCode(), notification)
        } else {
            playAlarmFile(context)
        }
    }

    fun test() {
        ensureChannel()
        if (notificationsAllowed()) {
            val intent = PendingIntent.getActivity(
                context,
                TEST_REQUEST,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            manager.notify(
                TEST_NOTIFICATION_ID,
                NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                    .setContentTitle("Test notification")
                    .setContentText("Timer alerts are ready.")
                    .setContentIntent(intent)
                    .setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_MAX)
                    .build(),
            )
        } else {
            playAlarmFile(context)
        }
    }

    private fun notificationsAllowed(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    companion object {
        const val CHANNEL_ID = "timer_alerts"
        const val EXTRA_OPEN_COMPLETION = "open_timer_completion"
        private const val TEST_REQUEST = 0x544d
        private const val TEST_NOTIFICATION_ID = 0x544d

        private fun playAlarmFile(context: Context) {
            val player = MediaPlayer()
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            val sound = Uri.parse("android.resource://${context.packageName}/${R.raw.timer_alarm}")
            player.setDataSource(context, sound)
            player.setOnPreparedListener {
                it.setOnCompletionListener(MediaPlayer::release)
                it.start()
            }
            player.prepareAsync()
        }
    }
}
