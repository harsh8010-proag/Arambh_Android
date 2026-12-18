package com.example.arambh.ui.timer

import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.example.arambh.R
import com.example.arambh.databinding.DialogFocusHistoryBinding
import com.example.arambh.util.DateTimeUtils
import com.example.arambh.util.FocusStatsPrefs
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import java.text.SimpleDateFormat
import java.util.Locale

class FocusHistoryBottomSheet : BottomSheetDialogFragment() {

    private var _binding: DialogFocusHistoryBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = DialogFocusHistoryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnCloseHistory.setOnClickListener { dismiss() }
        renderHistory()
    }

    private fun renderHistory() {
        val summary = FocusStatsPrefs.getHistorySummary(requireContext())

        binding.tvHistory7DaysTotal.text =
            DateTimeUtils.formatMinutesReadable(summary.last7DaysTotalMinutes)
        binding.tvHistoryStreak.text = resources.getQuantityString(
            R.plurals.history_streak_days,
            summary.currentStreakDays,
            summary.currentStreakDays
        )
        binding.tvHistoryAllTime.text =
            DateTimeUtils.formatMinutesReadable(summary.allTimeTotalMinutes)
        binding.tvHistoryBestDay.text = getString(
            R.string.history_best_day_format,
            DateTimeUtils.formatMinutesReadable(summary.bestDayMinutes)
        )

        render7DayChart(summary.last7Days)
        renderDailyList(summary.allDailyRecords, summary.bestDayMinutes)
    }

    private fun render7DayChart(
        last7Days: List<com.example.arambh.util.DailyFocusRecord>
    ) {
        val container = binding.llWeeklyBarsChart
        container.removeAllViews()

        val maxMinutes = maxOf(last7Days.maxOfOrNull { it.minutes } ?: 0, 30)
        val density = resources.displayMetrics.density
        val maxBarHeightPx = (64 * density).toInt()
        val minBarHeightPx = (6 * density).toInt()
        val todayKey = DateTimeUtils.todayKey()

        val dayParser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val shortDayFmt = SimpleDateFormat("EEE", Locale.getDefault())

        last7Days.forEach { dayRecord ->
            val column = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    1f
                )
            }

            val minsLabel = TextView(requireContext()).apply {
                text = if (dayRecord.minutes > 0) "${dayRecord.minutes}m" else ""
                textSize = 10f
                setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                gravity = Gravity.CENTER
                maxLines = 1
            }

            val ratio = (dayRecord.minutes.toFloat() / maxMinutes.toFloat()).coerceIn(0f, 1f)
            val barHeight = if (dayRecord.minutes <= 0) {
                minBarHeightPx
            } else {
                (minBarHeightPx + (maxBarHeightPx - minBarHeightPx) * ratio).toInt()
            }

            val isToday = dayRecord.dateKey == todayKey
            val barView = View(requireContext()).apply {
                layoutParams = LinearLayout.LayoutParams(
                    (18 * density).toInt(),
                    barHeight
                ).apply {
                    topMargin = (4 * density).toInt()
                    bottomMargin = (6 * density).toInt()
                }
                setBackgroundResource(R.drawable.bg_tag_pill)
                backgroundTintList = android.content.res.ColorStateList.valueOf(
                    when {
                        dayRecord.minutes <= 0 -> ContextCompat.getColor(context, R.color.divider_subtle)
                        isToday -> ContextCompat.getColor(context, R.color.brand_orange)
                        else -> ContextCompat.getColor(context, R.color.brand_gold)
                    }
                )
            }

            val dayShort = try {
                val parsed = dayParser.parse(dayRecord.dateKey)
                if (parsed != null) shortDayFmt.format(parsed) else dayRecord.dateKey.takeLast(2)
            } catch (_: Exception) {
                dayRecord.dateKey.takeLast(2)
            }

            val dayLabel = TextView(requireContext()).apply {
                text = dayShort
                textSize = 11f
                setTextColor(
                    ContextCompat.getColor(
                        context,
                        if (isToday) R.color.brand_orange_dark else R.color.text_secondary
                    )
                )
                if (isToday) setTypeface(typeface, android.graphics.Typeface.BOLD)
                gravity = Gravity.CENTER
            }

            column.addView(minsLabel)
            column.addView(barView)
            column.addView(dayLabel)
            container.addView(column)
        }
    }

    private fun renderDailyList(
        records: List<com.example.arambh.util.DailyFocusRecord>,
        bestDayMinutes: Int
    ) {
        val listContainer = binding.llHistoryDaysList
        listContainer.removeAllViews()

        if (records.isEmpty()) {
            binding.tvHistoryEmpty.visibility = View.VISIBLE
            listContainer.visibility = View.GONE
            return
        }

        binding.tvHistoryEmpty.visibility = View.GONE
        listContainer.visibility = View.VISIBLE

        val scaleMax = maxOf(bestDayMinutes, 30)
        val inflater = LayoutInflater.from(requireContext())

        records.take(30).forEachIndexed { index, record ->
            val rowView = inflater.inflate(R.layout.item_focus_history_day, listContainer, false)
            val tvDate = rowView.findViewById<TextView>(R.id.tvHistoryDate)
            val tvMeta = rowView.findViewById<TextView>(R.id.tvHistoryMeta)
            val tvDuration = rowView.findViewById<TextView>(R.id.tvHistoryDuration)
            val pbBar = rowView.findViewById<ProgressBar>(R.id.pbHistoryDayBar)

            tvDate.text = DateTimeUtils.formatDateKeyFriendly(record.dateKey)
            val sessionsText = resources.getQuantityString(
                R.plurals.history_sessions_count,
                record.sessionsCount,
                record.sessionsCount
            )
            tvMeta.text = if (!record.lastSubject.isNullOrBlank()) {
                "$sessionsText · ${record.lastSubject}"
            } else {
                sessionsText
            }
            tvDuration.text = DateTimeUtils.formatMinutesReadable(record.minutes)

            val percent = ((record.minutes * 100f) / scaleMax.toFloat()).toInt().coerceIn(4, 100)
            pbBar.progress = percent

            listContainer.addView(rowView)

            if (index < records.take(30).lastIndex) {
                val divider = View(requireContext()).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        (1 * resources.displayMetrics.density).toInt().coerceAtLeast(1)
                    )
                    setBackgroundColor(ContextCompat.getColor(context, R.color.divider_subtle))
                }
                listContainer.addView(divider)
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "FocusHistoryBottomSheet"

        fun newInstance(): FocusHistoryBottomSheet = FocusHistoryBottomSheet()
    }
}
