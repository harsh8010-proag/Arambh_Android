package com.example.arambh.util

import android.graphics.Color
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object DateTimeUtils {

    private const val FORTY_EIGHT_HOURS_MILLIS = 48L * 60L * 60L * 1000L

    fun formatDashboardDate(millis: Long = System.currentTimeMillis()): String {
        val formatter = SimpleDateFormat("EEEE, MMM d", Locale.getDefault())
        return formatter.format(Date(millis))
    }

    fun formatTaskDueDateTime(millis: Long): String {
        val formatter = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
        return formatter.format(Date(millis))
    }

    fun formatDateOnly(millis: Long): String {
        val formatter = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
        return formatter.format(Date(millis))
    }

    fun formatTimeOnly(millis: Long): String {
        val formatter = SimpleDateFormat("h:mm a", Locale.getDefault())
        return formatter.format(Date(millis))
    }

    fun urgentDeadlineCutoffMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        return nowMillis + FORTY_EIGHT_HOURS_MILLIS
    }

    /**
     * Converts [Calendar.DAY_OF_WEEK] into 1 = Monday .. 7 = Sunday
     * matching [com.example.arambh.data.local.entity.StudySession.dayOfWeek].
     */
    fun currentDayOfWeekOneToSeven(): Int {
        return when (Calendar.getInstance().get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> 1
            Calendar.TUESDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5
            Calendar.SATURDAY -> 6
            Calendar.SUNDAY -> 7
            else -> 1
        }
    }

    fun parseColorOrDefault(colorCode: String?, fallbackHex: String = "#FF6B1A"): Int {
        return try {
            Color.parseColor(colorCode ?: fallbackHex)
        } catch (_: IllegalArgumentException) {
            Color.parseColor(fallbackHex)
        }
    }

    fun formatTime24h(hourOfDay: Int, minute: Int): String {
        return String.format(Locale.US, "%02d:%02d", hourOfDay, minute)
    }

    fun format24hToDisplay(hhmm: String): String {
        val parts = hhmm.split(":")
        val hour = parts.getOrNull(0)?.toIntOrNull() ?: return hhmm
        val minute = parts.getOrNull(1)?.toIntOrNull() ?: return hhmm
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
        }
        return SimpleDateFormat("hh:mm a", Locale.getDefault()).format(cal.time)
    }

    fun formatTimeSlotRange(start24h: String, end24h: String): String {
        return "${format24hToDisplay(start24h)} – ${format24hToDisplay(end24h)}"
    }

    fun todayKey(): String {
        return dateKeyOffset(0)
    }

    fun yesterdayKey(): String {
        return dateKeyOffset(-1)
    }

    fun dateKeyOffset(daysOffset: Int): String {
        val cal = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, daysOffset)
        }
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
    }

    fun formatDateKeyFriendly(dateKey: String): String {
        if (dateKey == todayKey()) return "Today"
        if (dateKey == yesterdayKey()) return "Yesterday"
        return try {
            val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val date = parser.parse(dateKey) ?: return dateKey
            SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(date)
        } catch (_: Exception) {
            dateKey
        }
    }

    fun formatMinutesReadable(totalMinutes: Int): String {
        val safe = totalMinutes.coerceAtLeast(0)
        val hours = safe / 60
        val mins = safe % 60
        return when {
            hours > 0 && mins > 0 -> "${hours}h ${mins}m"
            hours > 0 -> "${hours}h"
            else -> "$safe min"
        }
    }

    fun formatCountdown(remainingMillis: Long): String {
        val totalSeconds = ((remainingMillis + 999L) / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun durationMinutesBetween24h(start24h: String, end24h: String): Int {
        val startParts = start24h.split(":")
        val endParts = end24h.split(":")
        val startH = startParts.getOrNull(0)?.toIntOrNull() ?: return 0
        val startM = startParts.getOrNull(1)?.toIntOrNull() ?: return 0
        val endH = endParts.getOrNull(0)?.toIntOrNull() ?: return 0
        val endM = endParts.getOrNull(1)?.toIntOrNull() ?: return 0
        val startTotal = startH * 60 + startM
        val endTotal = endH * 60 + endM
        return (endTotal - startTotal).coerceAtLeast(0)
    }
}
