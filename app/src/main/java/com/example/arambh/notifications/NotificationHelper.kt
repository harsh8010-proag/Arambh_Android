package com.example.arambh.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.arambh.MainActivity
import com.example.arambh.R

object NotificationHelper {

    const val CHANNEL_ID = "smart_arambh_task_reminders_v2"
    const val TIMER_ALARM_CHANNEL_ID = "smart_arambh_timer_alarm_v2"
    const val TIMER_ALARM_NOTIFICATION_ID = 9001

    const val EXTRA_OPEN_TAB = "extra_open_tab"
    const val TAB_TIMER = "timer"
    const val TAB_TASKS = "tasks"

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                val audioAttrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()

                val taskChannel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = context.getString(R.string.notification_channel_description)
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0L, 350L, 180L, 350L)
                    enableLights(true)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    if (alarmSound != null) {
                        setSound(alarmSound, audioAttrs)
                    }
                }
                manager.createNotificationChannel(taskChannel)
            }

            if (manager.getNotificationChannel(TIMER_ALARM_CHANNEL_ID) == null) {
                val timerChannel = NotificationChannel(
                    TIMER_ALARM_CHANNEL_ID,
                    context.getString(R.string.timer_channel_name),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = context.getString(R.string.timer_channel_description)
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0L, 500L, 300L, 500L)
                    enableLights(true)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    // Sound is played loudly on USAGE_ALARM by TimerAlarmService MediaPlayer
                    setSound(null, null)
                }
                manager.createNotificationChannel(timerChannel)
            }
        }
    }

    fun showTaskReminderNotification(
        context: Context,
        taskId: Long,
        taskTitle: String,
        subjectName: String?
    ) {
        if (!hasNotificationPermission(context)) return

        ensureChannels(context)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TAB, TAB_TASKS)
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            taskId.toInt(),
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val bodyText = if (!subjectName.isNullOrBlank()) {
            "$taskTitle · $subjectName"
        } else {
            taskTitle
        }

        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_flame)
            .setColor(ContextCompat.getColor(context, R.color.brand_orange))
            .setContentTitle(context.getString(R.string.notification_reminder_title))
            .setContentText(bodyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setSound(soundUri)
            .setVibrate(longArrayOf(0L, 350L, 180L, 350L))
            .setDefaults(NotificationCompat.DEFAULT_LIGHTS)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(taskId.toInt(), notification)
        } catch (_: SecurityException) {
            // Permission revoked at runtime; fail safely.
        }
    }

    fun buildTimerAlarmNotification(
        context: Context,
        durationMinutes: Int,
        isFocusMode: Boolean,
        subjectName: String?,
        ongoing: Boolean
    ): Notification {
        ensureChannels(context)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_TAB, TAB_TIMER)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            TIMER_ALARM_NOTIFICATION_ID,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_STOP_TIMER_ALARM
        }
        val stopPendingIntent = PendingIntent.getBroadcast(
            context,
            TIMER_ALARM_NOTIFICATION_ID + 1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (isFocusMode) {
            context.getString(R.string.timer_notification_focus_title)
        } else {
            context.getString(R.string.timer_notification_break_title)
        }

        val body = if (isFocusMode) {
            context.getString(
                R.string.timer_notification_focus_body,
                durationMinutes,
                subjectName ?: context.getString(R.string.app_name)
            )
        } else {
            context.getString(R.string.timer_notification_break_body, durationMinutes)
        }

        val builder = NotificationCompat.Builder(context, TIMER_ALARM_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_flame)
            .setColor(ContextCompat.getColor(context, R.color.brand_orange))
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setContentIntent(contentPendingIntent)

        if (ongoing) {
            builder.addAction(
                0,
                context.getString(R.string.timer_action_stop_alarm),
                stopPendingIntent
            )
            builder.setFullScreenIntent(contentPendingIntent, true)
        }

        return builder.build()
    }
}
