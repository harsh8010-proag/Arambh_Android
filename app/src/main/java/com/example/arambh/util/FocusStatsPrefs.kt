package com.example.arambh.util

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

data class DailyFocusStats(
    val minutes: Int,
    val lastSubject: String?
)

data class DailyFocusRecord(
    val dateKey: String,
    val minutes: Int,
    val sessionsCount: Int,
    val lastSubject: String?
)

data class FocusSessionRecord(
    val id: String,
    val dateKey: String,
    val timestampMillis: Long,
    val durationMinutes: Int,
    val subjectName: String?
)

data class FocusHistorySummary(
    val todayMinutes: Int,
    val yesterdayMinutes: Int,
    val last7DaysTotalMinutes: Int,
    val allTimeTotalMinutes: Int,
    val currentStreakDays: Int,
    val bestDayMinutes: Int,
    val last7Days: List<DailyFocusRecord>,
    val allDailyRecords: List<DailyFocusRecord>,
    val recentSessions: List<FocusSessionRecord>
)

data class ActiveTimerState(
    val isRunning: Boolean,
    val isFocusMode: Boolean,
    val totalDurationMillis: Long,
    val endWallClockMillis: Long,
    val pausedRemainingMillis: Long,
    val subjectName: String?,
    val sessionId: String?
)

object FocusStatsPrefs {

    private const val PREFS_NAME = "smart_arambh_focus_prefs"
    private const val KEY_DATE = "focus_date"
    private const val KEY_MINUTES = "focus_minutes"
    private const val KEY_LAST_SUBJECT = "focus_last_subject"

    private const val KEY_DAILY_HISTORY_JSON = "focus_daily_history_json"
    private const val KEY_SESSION_LOGS_JSON = "focus_session_logs_json"
    private const val KEY_LOGGED_SESSION_IDS = "focus_logged_session_ids"

    private const val KEY_PREFERRED_FOCUS_MINUTES = "preferred_focus_minutes"
    private const val KEY_PREFERRED_BREAK_MINUTES = "preferred_break_minutes"

    private const val KEY_TIMER_RUNNING = "timer_running"
    private const val KEY_TIMER_FOCUS_MODE = "timer_focus_mode"
    private const val KEY_TIMER_TOTAL_MS = "timer_total_ms"
    private const val KEY_TIMER_END_MS = "timer_end_ms"
    private const val KEY_TIMER_PAUSED_REMAINING_MS = "timer_paused_remaining_ms"
    private const val KEY_TIMER_SUBJECT = "timer_subject"
    private const val KEY_TIMER_SESSION_ID = "timer_session_id"

    private const val DEFAULT_FOCUS_MINUTES = 25
    private const val DEFAULT_BREAK_MINUTES = 5
    private const val MAX_STORED_SESSIONS = 60
    private const val MAX_LOGGED_IDS = 80

    @Synchronized
    fun getTodayStats(context: Context): DailyFocusStats {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val history = loadDailyHistoryMap(prefs)
        val today = DateTimeUtils.todayKey()
        val record = history[today]
        return DailyFocusStats(
            minutes = record?.minutes ?: 0,
            lastSubject = record?.lastSubject
        )
    }

    @Synchronized
    fun getYesterdayMinutes(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val history = loadDailyHistoryMap(prefs)
        return history[DateTimeUtils.yesterdayKey()]?.minutes ?: 0
    }

    @Synchronized
    fun addFocusMinutes(
        context: Context,
        minutesToAdd: Int,
        subjectName: String?,
        sessionId: String? = null
    ): DailyFocusStats {
        if (minutesToAdd <= 0) return getTodayStats(context)

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!sessionId.isNullOrBlank()) {
            val loggedIds = loadLoggedIds(prefs)
            if (loggedIds.contains(sessionId)) {
                return getTodayStats(context)
            }
            loggedIds.add(sessionId)
            saveLoggedIds(prefs, loggedIds)
        }

        val today = DateTimeUtils.todayKey()
        val history = loadDailyHistoryMap(prefs)
        val existing = history[today]
        val updatedMinutes = ((existing?.minutes ?: 0) + minutesToAdd).coerceAtLeast(0)
        val updatedSubject = subjectName?.takeIf { it.isNotBlank() } ?: existing?.lastSubject
        val updatedCount = (existing?.sessionsCount ?: 0) + 1

        history[today] = DailyFocusRecord(
            dateKey = today,
            minutes = updatedMinutes,
            sessionsCount = updatedCount,
            lastSubject = updatedSubject
        )
        saveDailyHistoryMap(prefs, history)

        val sessions = loadSessionLogs(prefs)
        sessions.add(
            0,
            FocusSessionRecord(
                id = sessionId ?: "${System.currentTimeMillis()}",
                dateKey = today,
                timestampMillis = System.currentTimeMillis(),
                durationMinutes = minutesToAdd,
                subjectName = subjectName?.takeIf { it.isNotBlank() }
            )
        )
        saveSessionLogs(prefs, sessions)

        prefs.edit {
            putString(KEY_DATE, today)
            putInt(KEY_MINUTES, updatedMinutes)
            if (updatedSubject != null) {
                putString(KEY_LAST_SUBJECT, updatedSubject)
            }
        }

        return DailyFocusStats(minutes = updatedMinutes, lastSubject = updatedSubject)
    }

    @Synchronized
    fun getHistorySummary(context: Context): FocusHistorySummary {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val history = loadDailyHistoryMap(prefs)
        val sessions = loadSessionLogs(prefs)

        val today = DateTimeUtils.todayKey()
        val yesterday = DateTimeUtils.yesterdayKey()

        val last7Days = (6 downTo 0).map { daysBack ->
            val key = DateTimeUtils.dateKeyOffset(-daysBack)
            history[key] ?: DailyFocusRecord(
                dateKey = key,
                minutes = 0,
                sessionsCount = 0,
                lastSubject = null
            )
        }

        val allRecords = history.values
            .filter { it.minutes > 0 }
            .sortedByDescending { it.dateKey }

        var streak = 0
        var offset = if ((history[today]?.minutes ?: 0) > 0) 0 else -1
        while (true) {
            val key = DateTimeUtils.dateKeyOffset(offset)
            val mins = history[key]?.minutes ?: 0
            if (mins > 0) {
                streak++
                offset--
            } else {
                break
            }
        }

        return FocusHistorySummary(
            todayMinutes = history[today]?.minutes ?: 0,
            yesterdayMinutes = history[yesterday]?.minutes ?: 0,
            last7DaysTotalMinutes = last7Days.sumOf { it.minutes },
            allTimeTotalMinutes = history.values.sumOf { it.minutes },
            currentStreakDays = streak,
            bestDayMinutes = history.values.maxOfOrNull { it.minutes } ?: 0,
            last7Days = last7Days,
            allDailyRecords = allRecords,
            recentSessions = sessions
        )
    }

    fun getPreferredFocusMinutes(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_PREFERRED_FOCUS_MINUTES, DEFAULT_FOCUS_MINUTES).coerceAtLeast(1)
    }

    fun setPreferredFocusMinutes(context: Context, minutes: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit { putInt(KEY_PREFERRED_FOCUS_MINUTES, minutes.coerceAtLeast(1)) }
    }

    fun getPreferredBreakMinutes(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_PREFERRED_BREAK_MINUTES, DEFAULT_BREAK_MINUTES).coerceAtLeast(1)
    }

    fun setPreferredBreakMinutes(context: Context, minutes: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit { putInt(KEY_PREFERRED_BREAK_MINUTES, minutes.coerceAtLeast(1)) }
    }

    fun saveActiveTimerState(context: Context, state: ActiveTimerState) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit {
            putBoolean(KEY_TIMER_RUNNING, state.isRunning)
            putBoolean(KEY_TIMER_FOCUS_MODE, state.isFocusMode)
            putLong(KEY_TIMER_TOTAL_MS, state.totalDurationMillis)
            putLong(KEY_TIMER_END_MS, state.endWallClockMillis)
            putLong(KEY_TIMER_PAUSED_REMAINING_MS, state.pausedRemainingMillis)
            putString(KEY_TIMER_SUBJECT, state.subjectName)
            putString(KEY_TIMER_SESSION_ID, state.sessionId)
        }
    }

    fun getActiveTimerState(context: Context): ActiveTimerState? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_TIMER_TOTAL_MS)) return null
        val totalMs = prefs.getLong(KEY_TIMER_TOTAL_MS, 0L)
        if (totalMs <= 0L) return null
        return ActiveTimerState(
            isRunning = prefs.getBoolean(KEY_TIMER_RUNNING, false),
            isFocusMode = prefs.getBoolean(KEY_TIMER_FOCUS_MODE, true),
            totalDurationMillis = totalMs,
            endWallClockMillis = prefs.getLong(KEY_TIMER_END_MS, 0L),
            pausedRemainingMillis = prefs.getLong(KEY_TIMER_PAUSED_REMAINING_MS, totalMs),
            subjectName = prefs.getString(KEY_TIMER_SUBJECT, null),
            sessionId = prefs.getString(KEY_TIMER_SESSION_ID, null)
        )
    }

    fun clearActiveTimerState(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit {
            remove(KEY_TIMER_RUNNING)
            remove(KEY_TIMER_FOCUS_MODE)
            remove(KEY_TIMER_TOTAL_MS)
            remove(KEY_TIMER_END_MS)
            remove(KEY_TIMER_PAUSED_REMAINING_MS)
            remove(KEY_TIMER_SUBJECT)
            remove(KEY_TIMER_SESSION_ID)
        }
    }

    private fun loadDailyHistoryMap(prefs: SharedPreferences): MutableMap<String, DailyFocusRecord> {
        val map = linkedMapOf<String, DailyFocusRecord>()
        val rawJson = prefs.getString(KEY_DAILY_HISTORY_JSON, null)
        if (!rawJson.isNullOrBlank()) {
            try {
                val arr = JSONArray(rawJson)
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val dateKey = obj.optString("dateKey")
                    if (dateKey.isNotBlank()) {
                        map[dateKey] = DailyFocusRecord(
                            dateKey = dateKey,
                            minutes = obj.optInt("minutes", 0),
                            sessionsCount = obj.optInt("sessionsCount", 0),
                            lastSubject = obj.optString("lastSubject").takeIf { it.isNotBlank() }
                        )
                    }
                }
            } catch (_: Exception) {
                // Ignore corrupted JSON and rebuild safely.
            }
        }

        // Preserve any legacy single-day entry if not yet in history map.
        val legacyDate = prefs.getString(KEY_DATE, null)
        val legacyMinutes = prefs.getInt(KEY_MINUTES, 0)
        val legacySubject = prefs.getString(KEY_LAST_SUBJECT, null)
        if (!legacyDate.isNullOrBlank() && legacyMinutes > 0 && !map.containsKey(legacyDate)) {
            map[legacyDate] = DailyFocusRecord(
                dateKey = legacyDate,
                minutes = legacyMinutes,
                sessionsCount = 1,
                lastSubject = legacySubject
            )
            saveDailyHistoryMap(prefs, map)
        }

        return map
    }

    private fun saveDailyHistoryMap(prefs: SharedPreferences, map: Map<String, DailyFocusRecord>) {
        val arr = JSONArray()
        map.values.sortedByDescending { it.dateKey }.take(180).forEach { record ->
            arr.put(
                JSONObject().apply {
                    put("dateKey", record.dateKey)
                    put("minutes", record.minutes)
                    put("sessionsCount", record.sessionsCount)
                    put("lastSubject", record.lastSubject ?: "")
                }
            )
        }
        prefs.edit { putString(KEY_DAILY_HISTORY_JSON, arr.toString()) }
    }

    private fun loadSessionLogs(prefs: SharedPreferences): MutableList<FocusSessionRecord> {
        val list = mutableListOf<FocusSessionRecord>()
        val rawJson = prefs.getString(KEY_SESSION_LOGS_JSON, null) ?: return list
        try {
            val arr = JSONArray(rawJson)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    FocusSessionRecord(
                        id = obj.optString("id"),
                        dateKey = obj.optString("dateKey"),
                        timestampMillis = obj.optLong("timestampMillis"),
                        durationMinutes = obj.optInt("durationMinutes"),
                        subjectName = obj.optString("subjectName").takeIf { it.isNotBlank() }
                    )
                )
            }
        } catch (_: Exception) {
            // Ignore corrupted JSON.
        }
        return list
    }

    private fun saveSessionLogs(prefs: SharedPreferences, sessions: List<FocusSessionRecord>) {
        val arr = JSONArray()
        sessions.take(MAX_STORED_SESSIONS).forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("dateKey", s.dateKey)
                    put("timestampMillis", s.timestampMillis)
                    put("durationMinutes", s.durationMinutes)
                    put("subjectName", s.subjectName ?: "")
                }
            )
        }
        prefs.edit { putString(KEY_SESSION_LOGS_JSON, arr.toString()) }
    }

    private fun loadLoggedIds(prefs: SharedPreferences): MutableList<String> {
        val raw = prefs.getString(KEY_LOGGED_SESSION_IDS, null) ?: return mutableListOf()
        return try {
            val arr = JSONArray(raw)
            MutableList(arr.length()) { i -> arr.getString(i) }
        } catch (_: Exception) {
            mutableListOf()
        }
    }

    private fun saveLoggedIds(prefs: SharedPreferences, ids: List<String>) {
        val arr = JSONArray()
        ids.takeLast(MAX_LOGGED_IDS).forEach { arr.put(it) }
        prefs.edit { putString(KEY_LOGGED_SESSION_IDS, arr.toString()) }
    }
}
