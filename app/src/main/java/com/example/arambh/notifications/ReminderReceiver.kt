package com.example.arambh.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import com.example.arambh.util.FocusStatsPrefs

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "StudyGrid::AlarmWakeLock"
        )
        wakeLock.acquire(5_000L)

        try {
            when (intent.action) {
                ACTION_FOCUS_TIMER_ALARM -> {
                    val sessionId = intent.getStringExtra(EXTRA_SESSION_ID)
                        ?: "${System.currentTimeMillis()}"
                    val durationMinutes = intent.getIntExtra(EXTRA_DURATION_MINUTES, 25)
                    val isFocusMode = intent.getBooleanExtra(EXTRA_IS_FOCUS_MODE, true)
                    val subjectName = intent.getStringExtra(EXTRA_SUBJECT_NAME)

                    if (isFocusMode && durationMinutes > 0) {
                        FocusStatsPrefs.addFocusMinutes(
                            context = context,
                            minutesToAdd = durationMinutes,
                            subjectName = subjectName,
                            sessionId = sessionId
                        )
                    }
                    FocusStatsPrefs.clearActiveTimerState(context)

                    TimerAlarmService.triggerAlarm(
                        context = context,
                        sessionId = sessionId,
                        durationMinutes = durationMinutes,
                        isFocusMode = isFocusMode,
                        subjectName = subjectName
                    )
                }

                ACTION_STOP_TIMER_ALARM -> {
                    TimerAlarmService.stopAlarm(context)
                }

                else -> {
                    val taskId = intent.getLongExtra(EXTRA_TASK_ID, 0L)
                    val taskTitle = intent.getStringExtra(EXTRA_TASK_TITLE)
                        ?.takeIf { it.isNotBlank() } ?: return
                    val subjectName = intent.getStringExtra(EXTRA_SUBJECT_NAME)

                    ReminderScheduler.removeSavedReminderRecord(context, taskId)
                    NotificationHelper.showTaskReminderNotification(
                        context = context,
                        taskId = taskId,
                        taskTitle = taskTitle,
                        subjectName = subjectName
                    )
                }
            }
        } finally {
            if (wakeLock.isHeld) {
                wakeLock.release()
            }
        }
    }

    companion object {
        const val ACTION_TASK_REMINDER = "com.example.arambh.action.TASK_REMINDER"
        const val ACTION_FOCUS_TIMER_ALARM = "com.example.arambh.action.FOCUS_TIMER_ALARM"
        const val ACTION_STOP_TIMER_ALARM = "com.example.arambh.action.STOP_TIMER_ALARM"

        const val EXTRA_TASK_ID = "extra_task_id"
        const val EXTRA_TASK_TITLE = "extra_task_title"
        const val EXTRA_SUBJECT_NAME = "extra_subject_name"
        const val EXTRA_SESSION_ID = "extra_session_id"
        const val EXTRA_DURATION_MINUTES = "extra_duration_minutes"
        const val EXTRA_IS_FOCUS_MODE = "extra_is_focus_mode"
    }
}
