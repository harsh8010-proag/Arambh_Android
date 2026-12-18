package com.example.arambh.notifications

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class TimerAlarmPayload(
    val sessionId: String,
    val durationMinutes: Int,
    val isFocusMode: Boolean,
    val subjectName: String?
)

object TimerAlarmState {
    private val _activeAlarm = MutableStateFlow<TimerAlarmPayload?>(null)
    val activeAlarm: StateFlow<TimerAlarmPayload?> = _activeAlarm.asStateFlow()

    @Volatile
    private var lastTriggeredSessionId: String? = null

    fun markTriggered(payload: TimerAlarmPayload): Boolean {
        if (lastTriggeredSessionId == payload.sessionId) {
            return false
        }
        lastTriggeredSessionId = payload.sessionId
        _activeAlarm.value = payload
        return true
    }

    fun clearAlarm() {
        _activeAlarm.value = null
    }
}

class TimerAlarmService : Service() {

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private val handler = Handler(Looper.getMainLooper())
    private var lastPayload: TimerAlarmPayload? = null

    private val autoStopRunnable = Runnable {
        val payload = lastPayload
        stopSoundAndVibration()
        if (payload != null && NotificationHelper.hasNotificationPermission(this)) {
            val summaryNotification = NotificationHelper.buildTimerAlarmNotification(
                context = this,
                durationMinutes = payload.durationMinutes,
                isFocusMode = payload.isFocusMode,
                subjectName = payload.subjectName,
                ongoing = false
            )
            stopForeground(STOP_FOREGROUND_DETACH)
            try {
                NotificationManagerCompat.from(this).notify(
                    NotificationHelper.TIMER_ALARM_NOTIFICATION_ID,
                    summaryNotification
                )
            } catch (_: SecurityException) {
            }
        } else {
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
        stopSelf()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_ALARM) {
            TimerAlarmState.clearAlarm()
            stopSoundAndVibration()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val sessionId = intent?.getStringExtra(EXTRA_SESSION_ID) ?: "${System.currentTimeMillis()}"
        val durationMinutes = intent?.getIntExtra(EXTRA_DURATION_MINUTES, 25) ?: 25
        val isFocusMode = intent?.getBooleanExtra(EXTRA_IS_FOCUS_MODE, true) ?: true
        val subjectName = intent?.getStringExtra(EXTRA_SUBJECT_NAME)

        val payload = TimerAlarmPayload(
            sessionId = sessionId,
            durationMinutes = durationMinutes,
            isFocusMode = isFocusMode,
            subjectName = subjectName
        )
        lastPayload = payload

        val notification = NotificationHelper.buildTimerAlarmNotification(
            context = this,
            durationMinutes = durationMinutes,
            isFocusMode = isFocusMode,
            subjectName = subjectName,
            ongoing = true
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NotificationHelper.TIMER_ALARM_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NotificationHelper.TIMER_ALARM_NOTIFICATION_ID, notification)
        }

        startAlarmSound()
        startVibration()

        handler.removeCallbacks(autoStopRunnable)
        handler.postDelayed(autoStopRunnable, AUTO_STOP_TIMEOUT_MS)

        return START_NOT_STICKY
    }

    private fun startAlarmSound() {
        stopMediaPlayerOnly()

        val candidates: List<Uri?> = listOf(
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
            Settings.System.DEFAULT_ALARM_ALERT_URI,
            Settings.System.DEFAULT_NOTIFICATION_URI
        )

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        for (uri in candidates) {
            if (uri == null) continue
            try {
                val player = MediaPlayer().apply {
                    setAudioAttributes(attrs)
                    setDataSource(this@TimerAlarmService, uri)
                    isLooping = true
                    prepare()
                    start()
                }
                mediaPlayer = player
                return
            } catch (_: Exception) {
                // Try next ringtone URI candidate
            }
        }
    }

    private fun startVibration() {
        stopVibrationOnly()

        val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            manager.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        vibrator = vib

        if (!vib.hasVibrator()) return

        val pattern = longArrayOf(0L, 650L, 350L, 650L, 350L)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val effect = VibrationEffect.createWaveform(pattern, 0)
            vib.vibrate(effect)
        } else {
            @Suppress("DEPRECATION")
            vib.vibrate(pattern, 0)
        }
    }

    private fun stopSoundAndVibration() {
        handler.removeCallbacks(autoStopRunnable)
        stopMediaPlayerOnly()
        stopVibrationOnly()
    }

    private fun stopMediaPlayerOnly() {
        mediaPlayer?.let { player ->
            try {
                if (player.isPlaying) {
                    player.stop()
                }
            } catch (_: Exception) {
            }
            try {
                player.release()
            } catch (_: Exception) {
            }
        }
        mediaPlayer = null
    }

    private fun stopVibrationOnly() {
        try {
            vibrator?.cancel()
        } catch (_: Exception) {
        }
        vibrator = null
    }

    override fun onDestroy() {
        stopSoundAndVibration()
        super.onDestroy()
    }

    companion object {
        private const val ACTION_START_ALARM = "com.example.arambh.action.START_TIMER_ALARM"
        private const val ACTION_STOP_ALARM = "com.example.arambh.action.STOP_TIMER_ALARM"
        private const val EXTRA_SESSION_ID = "extra_session_id"
        private const val EXTRA_DURATION_MINUTES = "extra_duration_minutes"
        private const val EXTRA_IS_FOCUS_MODE = "extra_is_focus_mode"
        private const val EXTRA_SUBJECT_NAME = "extra_subject_name"
        private const val AUTO_STOP_TIMEOUT_MS = 60_000L

        fun triggerAlarm(
            context: Context,
            sessionId: String,
            durationMinutes: Int,
            isFocusMode: Boolean,
            subjectName: String?
        ) {
            val payload = TimerAlarmPayload(
                sessionId = sessionId,
                durationMinutes = durationMinutes,
                isFocusMode = isFocusMode,
                subjectName = subjectName
            )
            if (!TimerAlarmState.markTriggered(payload)) {
                return
            }

            val intent = Intent(context, TimerAlarmService::class.java).apply {
                action = ACTION_START_ALARM
                putExtra(EXTRA_SESSION_ID, sessionId)
                putExtra(EXTRA_DURATION_MINUTES, durationMinutes)
                putExtra(EXTRA_IS_FOCUS_MODE, isFocusMode)
                putExtra(EXTRA_SUBJECT_NAME, subjectName)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopAlarm(context: Context) {
            TimerAlarmState.clearAlarm()
            val intent = Intent(context, TimerAlarmService::class.java).apply {
                action = ACTION_STOP_ALARM
            }
            try {
                context.stopService(intent)
            } catch (_: Exception) {
            }
            NotificationManagerCompat.from(context)
                .cancel(NotificationHelper.TIMER_ALARM_NOTIFICATION_ID)
        }
    }
}
