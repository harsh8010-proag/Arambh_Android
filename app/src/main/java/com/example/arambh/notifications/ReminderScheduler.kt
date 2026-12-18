package com.example.arambh.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.edit
import com.example.arambh.MainActivity
import com.example.arambh.util.FocusStatsPrefs
import org.json.JSONArray
import org.json.JSONObject

object ReminderScheduler {

    private const val PREFS_NAME = "smart_arambh_reminders_prefs"
    private const val KEY_SAVED_REMINDERS = "saved_task_reminders"
    private const val FOCUS_TIMER_REQUEST_CODE = 8801

    fun hasExactAlarmPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun buildExactAlarmSettingsIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
            data = Uri.parse("package:${context.packageName}")
        }
    }

    @Synchronized
    fun hasScheduledReminder(context: Context, taskId: Long): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_SAVED_REMINDERS, null) ?: return false
        val now = System.currentTimeMillis()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).any { i ->
                val obj = arr.getJSONObject(i)
                obj.optLong("taskId", -1L) == taskId && obj.optLong("triggerAtMillis", 0L) > now
            }
        } catch (_: Exception) {
            false
        }
    }

    fun scheduleTaskReminder(
        context: Context,
        taskId: Long,
        taskTitle: String,
        subjectName: String?,
        triggerAtMillis: Long
    ): Boolean {
        if (triggerAtMillis <= System.currentTimeMillis()) {
            return false
        }

        NotificationHelper.ensureChannels(context)
        saveReminderRecord(context, taskId, taskTitle, subjectName, triggerAtMillis)

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_TASK_REMINDER
            putExtra(ReminderReceiver.EXTRA_TASK_ID, taskId)
            putExtra(ReminderReceiver.EXTRA_TASK_TITLE, taskTitle)
            putExtra(ReminderReceiver.EXTRA_SUBJECT_NAME, subjectName)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            taskId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        scheduleExactOrFallback(context, alarmManager, triggerAtMillis, pendingIntent)
        return true
    }

    fun cancelTaskReminder(context: Context, taskId: Long) {
        removeSavedReminderRecord(context, taskId)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_TASK_REMINDER
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            taskId.toInt(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    fun scheduleFocusTimerAlarm(
        context: Context,
        sessionId: String,
        durationMinutes: Int,
        isFocusMode: Boolean,
        subjectName: String?,
        triggerAtMillis: Long
    ) {
        if (triggerAtMillis <= System.currentTimeMillis()) return

        NotificationHelper.ensureChannels(context)

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_FOCUS_TIMER_ALARM
            putExtra(ReminderReceiver.EXTRA_SESSION_ID, sessionId)
            putExtra(ReminderReceiver.EXTRA_DURATION_MINUTES, durationMinutes)
            putExtra(ReminderReceiver.EXTRA_IS_FOCUS_MODE, isFocusMode)
            putExtra(ReminderReceiver.EXTRA_SUBJECT_NAME, subjectName)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            FOCUS_TIMER_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        scheduleExactOrFallback(context, alarmManager, triggerAtMillis, pendingIntent, useAlarmClock = true)
    }

    fun cancelFocusTimerAlarm(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_FOCUS_TIMER_ALARM
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            FOCUS_TIMER_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    fun rescheduleAllPendingAlarms(context: Context) {
        val now = System.currentTimeMillis()
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_SAVED_REMINDERS, null)
        if (!raw.isNullOrBlank()) {
            val remaining = JSONArray()
            try {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val triggerAt = obj.optLong("triggerAtMillis", 0L)
                    if (triggerAt > now) {
                        val taskId = obj.optLong("taskId", 0L)
                        val title = obj.optString("taskTitle")
                        val subject = obj.optString("subjectName").takeIf { it.isNotBlank() }
                        if (taskId > 0L && title.isNotBlank()) {
                            scheduleTaskReminder(context, taskId, title, subject, triggerAt)
                            remaining.put(obj)
                        }
                    }
                }
            } catch (_: Exception) {
            }
            prefs.edit { putString(KEY_SAVED_REMINDERS, remaining.toString()) }
        }

        val activeTimer = FocusStatsPrefs.getActiveTimerState(context)
        if (activeTimer != null && activeTimer.isRunning && activeTimer.endWallClockMillis > now) {
            val durationMinutes = (activeTimer.totalDurationMillis / 60_000L).toInt().coerceAtLeast(1)
            scheduleFocusTimerAlarm(
                context = context,
                sessionId = activeTimer.sessionId ?: "${activeTimer.endWallClockMillis}",
                durationMinutes = durationMinutes,
                isFocusMode = activeTimer.isFocusMode,
                subjectName = activeTimer.subjectName,
                triggerAtMillis = activeTimer.endWallClockMillis
            )
        }
    }

    private fun scheduleExactOrFallback(
        context: Context,
        alarmManager: AlarmManager,
        triggerAtMillis: Long,
        operation: PendingIntent,
        useAlarmClock: Boolean = false
    ) {
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        if (canExact) {
            if (useAlarmClock) {
                val showIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(NotificationHelper.EXTRA_OPEN_TAB, NotificationHelper.TAB_TIMER)
                }
                val showPendingIntent = PendingIntent.getActivity(
                    context,
                    FOCUS_TIMER_REQUEST_CODE + 1,
                    showIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                alarmManager.setAlarmClock(
                    AlarmManager.AlarmClockInfo(triggerAtMillis, showPendingIntent),
                    operation
                )
            } else {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    operation
                )
            }
        } else {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                operation
            )
        }
    }

    @Synchronized
    private fun saveReminderRecord(
        context: Context,
        taskId: Long,
        taskTitle: String,
        subjectName: String?,
        triggerAtMillis: Long
    ) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val arr = JSONArray()
        val existingRaw = prefs.getString(KEY_SAVED_REMINDERS, null)
        if (!existingRaw.isNullOrBlank()) {
            try {
                val oldArr = JSONArray(existingRaw)
                for (i in 0 until oldArr.length()) {
                    val obj = oldArr.getJSONObject(i)
                    if (obj.optLong("taskId", -1L) != taskId) {
                        arr.put(obj)
                    }
                }
            } catch (_: Exception) {
            }
        }
        arr.put(
            JSONObject().apply {
                put("taskId", taskId)
                put("taskTitle", taskTitle)
                put("subjectName", subjectName ?: "")
                put("triggerAtMillis", triggerAtMillis)
            }
        )
        prefs.edit { putString(KEY_SAVED_REMINDERS, arr.toString()) }
    }

    @Synchronized
    fun removeSavedReminderRecord(context: Context, taskId: Long) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existingRaw = prefs.getString(KEY_SAVED_REMINDERS, null) ?: return
        val arr = JSONArray()
        try {
            val oldArr = JSONArray(existingRaw)
            for (i in 0 until oldArr.length()) {
                val obj = oldArr.getJSONObject(i)
                if (obj.optLong("taskId", -1L) != taskId) {
                    arr.put(obj)
                }
            }
            prefs.edit { putString(KEY_SAVED_REMINDERS, arr.toString()) }
        } catch (_: Exception) {
        }
    }
}
