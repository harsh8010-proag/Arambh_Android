package com.example.arambh.ui.schedule

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TableRow
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.arambh.R
import com.example.arambh.data.local.AppDatabase
import com.example.arambh.data.local.model.StudySessionWithSubject
import com.example.arambh.databinding.FragmentScheduleBinding
import com.example.arambh.util.DateTimeUtils
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ScheduleFragment : Fragment() {

    private var _binding: FragmentScheduleBinding? = null
    private val binding get() = _binding!!

    private val selectedDayOfWeek = MutableStateFlow(DateTimeUtils.currentDayOfWeekOneToSeven())
    private var isWeeklyTableMode: Boolean = false
    private lateinit var sessionAdapter: SessionAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentScheduleBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        isWeeklyTableMode = savedInstanceState?.getBoolean(KEY_WEEKLY_TABLE_MODE, false) ?: false

        setupViewModeToggle()
        setupDaySelector()
        setupRecyclerView()
        setupActionButtons()
        observeSessions()
        applyViewModeVisibility()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_WEEKLY_TABLE_MODE, isWeeklyTableMode)
    }

    private fun setupViewModeToggle() {
        binding.cgScheduleViewMode.check(
            if (isWeeklyTableMode) R.id.chipViewTable else R.id.chipViewDaily
        )
        binding.cgScheduleViewMode.setOnCheckedStateChangeListener { _, checkedIds ->
            val checkedId = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            isWeeklyTableMode = checkedId == R.id.chipViewTable
            applyViewModeVisibility()
        }
    }

    private fun applyViewModeVisibility() {
        if (_binding == null) return
        if (isWeeklyTableMode) {
            binding.hsvDaySelector.visibility = View.GONE
            binding.rvScheduleSessions.visibility = View.GONE
            binding.cardScheduleEmpty.visibility = View.GONE
            binding.svWeeklyTableContainer.visibility = View.VISIBLE
        } else {
            binding.svWeeklyTableContainer.visibility = View.GONE
            binding.hsvDaySelector.visibility = View.VISIBLE
            val hasItems = sessionAdapter.currentList.isNotEmpty()
            binding.rvScheduleSessions.visibility = if (hasItems) View.VISIBLE else View.GONE
            binding.cardScheduleEmpty.visibility = if (hasItems) View.GONE else View.VISIBLE
        }
    }

    private fun setupDaySelector() {
        val initialChipId = chipIdForDay(selectedDayOfWeek.value)
        binding.cgDaySelector.check(initialChipId)

        binding.cgDaySelector.setOnCheckedStateChangeListener { _, checkedIds ->
            val checkedId = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            selectedDayOfWeek.value = dayForChipId(checkedId)
        }
    }

    private fun setupRecyclerView() {
        sessionAdapter = SessionAdapter(
            onEditClick = { item ->
                SessionEditorBottomSheet.newInstance(
                    sessionId = item.session.id,
                    defaultDayOfWeek = item.session.dayOfWeek
                ).show(childFragmentManager, SessionEditorBottomSheet.TAG)
            },
            onDeleteClick = { item ->
                confirmDeleteSession(item)
            }
        )
        binding.rvScheduleSessions.layoutManager = LinearLayoutManager(requireContext())
        binding.rvScheduleSessions.adapter = sessionAdapter
    }

    private fun setupActionButtons() {
        binding.btnAddSlot.setOnClickListener {
            SessionEditorBottomSheet.newInstance(
                sessionId = null,
                defaultDayOfWeek = selectedDayOfWeek.value
            ).show(childFragmentManager, SessionEditorBottomSheet.TAG)
        }

        binding.btnManageSubjects.setOnClickListener {
            ManageSubjectsBottomSheet.newInstance()
                .show(childFragmentManager, ManageSubjectsBottomSheet.TAG)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeSessions() {
        val sessionDao = AppDatabase.getInstance(requireContext()).studySessionDao()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    selectedDayOfWeek.flatMapLatest { day ->
                        sessionDao.observeSessionsForDay(day)
                    }.collect { sessions ->
                        sessionAdapter.submitList(sessions)
                        if (!isWeeklyTableMode) {
                            val isEmpty = sessions.isEmpty()
                            binding.cardScheduleEmpty.visibility =
                                if (isEmpty) View.VISIBLE else View.GONE
                            binding.rvScheduleSessions.visibility =
                                if (isEmpty) View.GONE else View.VISIBLE
                        }
                        if (sessions.isEmpty()) {
                            binding.tvScheduleEmpty.text = getString(
                                R.string.schedule_empty_day,
                                dayFullName(selectedDayOfWeek.value)
                            )
                        }
                    }
                }

                launch {
                    sessionDao.observeAllWithSubject().collect { allSessions ->
                        renderWeeklyTable(allSessions)
                    }
                }
            }
        }
    }

    private fun renderWeeklyTable(allSessions: List<StudySessionWithSubject>) {
        if (_binding == null) return

        val totalSlots = allSessions.size
        val totalMinutes = allSessions.sumOf {
            DateTimeUtils.durationMinutesBetween24h(it.session.startTime, it.session.endTime)
        }
        val uniqueSubjectsCount = allSessions.map { it.session.subjectId }.distinct().size
        binding.tvWeeklySummary.text = getString(
            R.string.schedule_weekly_summary_format,
            totalSlots,
            DateTimeUtils.formatMinutesReadable(totalMinutes),
            uniqueSubjectsCount
        )

        if (allSessions.isEmpty()) {
            binding.cardWeeklyTableEmpty.visibility = View.VISIBLE
            binding.cardWeeklyGrid.visibility = View.GONE
            binding.tvWeeklyAnalysisHeader.visibility = View.GONE
            binding.cardSubjectAnalysis.visibility = View.GONE
            return
        }

        binding.cardWeeklyTableEmpty.visibility = View.GONE
        binding.cardWeeklyGrid.visibility = View.VISIBLE
        binding.tvWeeklyAnalysisHeader.visibility = View.VISIBLE
        binding.cardSubjectAnalysis.visibility = View.VISIBLE

        val daysColumn = binding.llWeeklyDaysColumn
        val table = binding.tableWeeklyGrid
        daysColumn.removeAllViews()
        table.removeAllViews()

        val headerHeight = dp(48)
        val dayRowHeight = dp(62)
        val slotColWidth = dp(108)
        val dividerColor = ContextCompat.getColor(requireContext(), R.color.divider_subtle)
        val surfaceVariantColor = ContextCompat.getColor(requireContext(), R.color.surface_variant)
        val textPrimaryColor = ContextCompat.getColor(requireContext(), R.color.text_primary)
        val textSecondaryColor = ContextCompat.getColor(requireContext(), R.color.text_secondary)
        val todayHeaderBg = ContextCompat.getColor(requireContext(), R.color.brand_amber_soft)
        val todayHeaderText = ContextCompat.getColor(requireContext(), R.color.brand_orange_dark)
        val todayDay = DateTimeUtils.currentDayOfWeekOneToSeven()

        val dayLabels = listOf(
            getString(R.string.day_mon),
            getString(R.string.day_tue),
            getString(R.string.day_wed),
            getString(R.string.day_thu),
            getString(R.string.day_fri),
            getString(R.string.day_sat),
            getString(R.string.day_sun)
        )

        // Group sessions by unique time slot (startTime, endTime)
        val distinctTimeSlots = allSessions
            .map { it.session.startTime to it.session.endTime }
            .distinct()
            .sortedWith(compareBy({ it.first }, { it.second }))

        val sessionLookup = allSessions.groupBy {
            Triple(it.session.dayOfWeek, it.session.startTime, it.session.endTime)
        }

        // 1. Frozen Left Column: "Day" Header + Mon..Sun rows
        daysColumn.addView(
            TextView(requireContext()).apply {
                text = getString(R.string.schedule_table_day_col)
                setTextColor(textSecondaryColor)
                setBackgroundColor(surfaceVariantColor)
                textSize = 12f
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    headerHeight
                )
            }
        )
        daysColumn.addView(
            View(requireContext()).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(1).coerceAtLeast(1)
                )
                setBackgroundColor(dividerColor)
            }
        )

        dayLabels.forEachIndexed { index, label ->
            val dayNum = index + 1
            val isToday = dayNum == todayDay
            daysColumn.addView(
                TextView(requireContext()).apply {
                    text = label
                    setTextColor(if (isToday) todayHeaderText else textPrimaryColor)
                    if (isToday) setBackgroundColor(todayHeaderBg)
                    textSize = 12.5f
                    setTypeface(typeface, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dayRowHeight
                    )
                    setOnClickListener {
                        SessionEditorBottomSheet.newInstance(
                            sessionId = null,
                            defaultDayOfWeek = dayNum
                        ).show(childFragmentManager, SessionEditorBottomSheet.TAG)
                    }
                }
            )
            if (index < dayLabels.lastIndex) {
                daysColumn.addView(
                    View(requireContext()).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            dp(1).coerceAtLeast(1)
                        )
                        setBackgroundColor(dividerColor)
                    }
                )
            }
        }

        // 2. Right Scrollable Table: Time Slots Header Row + 7 Day Rows
        val headerRow = TableRow(requireContext()).apply {
            setBackgroundColor(surfaceVariantColor)
        }
        distinctTimeSlots.forEach { (startTime, endTime) ->
            val timeHeaderCell = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(4), dp(8), dp(4))
                minimumWidth = slotColWidth
                layoutParams = TableRow.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    headerHeight
                )
            }
            timeHeaderCell.addView(
                TextView(requireContext()).apply {
                    text = DateTimeUtils.format24hToDisplay(startTime)
                    setTextColor(textPrimaryColor)
                    textSize = 11.5f
                    setTypeface(typeface, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    maxLines = 1
                }
            )
            timeHeaderCell.addView(
                TextView(requireContext()).apply {
                    text = DateTimeUtils.format24hToDisplay(endTime)
                    setTextColor(textSecondaryColor)
                    textSize = 10.5f
                    gravity = Gravity.CENTER
                    maxLines = 1
                }
            )
            headerRow.addView(timeHeaderCell)
        }
        table.addView(headerRow)
        table.addView(createHorizontalDivider(dividerColor))

        dayLabels.forEachIndexed { dayIndex, _ ->
            val dayNum = dayIndex + 1
            val isToday = dayNum == todayDay
            val row = TableRow(requireContext()).apply {
                if (isToday) {
                    setBackgroundColor(ColorUtils.setAlphaComponent(todayHeaderBg, 70))
                }
            }

            distinctTimeSlots.forEach { (startTime, endTime) ->
                val cellSessions = sessionLookup[Triple(dayNum, startTime, endTime)].orEmpty()
                val cellContainer = LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(6), dp(6), dp(6), dp(6))
                    minimumWidth = slotColWidth
                    layoutParams = TableRow.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        dayRowHeight
                    )
                }

                if (cellSessions.isEmpty()) {
                    val emptyCell = TextView(requireContext()).apply {
                        text = "—"
                        setTextColor(ContextCompat.getColor(context, R.color.text_muted))
                        textSize = 13f
                        gravity = Gravity.CENTER
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        setOnClickListener {
                            SessionEditorBottomSheet.newInstance(
                                sessionId = null,
                                defaultDayOfWeek = dayNum,
                                defaultStartTime = startTime,
                                defaultEndTime = endTime
                            ).show(childFragmentManager, SessionEditorBottomSheet.TAG)
                        }
                    }
                    cellContainer.addView(emptyCell)
                } else {
                    val primarySession = cellSessions.first()
                    val subjectColor = DateTimeUtils.parseColorOrDefault(primarySession.subject?.colorCode)
                    val pillBg = GradientDrawable().apply {
                        cornerRadius = dp(9).toFloat()
                        setColor(ColorUtils.setAlphaComponent(subjectColor, 34))
                        setStroke(dp(1).coerceAtLeast(1), ColorUtils.setAlphaComponent(subjectColor, 140))
                    }
                    val displayText = if (cellSessions.size == 1) {
                        primarySession.subject?.name ?: "Study"
                    } else {
                        "${primarySession.subject?.name ?: "Study"} +${cellSessions.size - 1}"
                    }
                    val pill = TextView(requireContext()).apply {
                        text = displayText
                        setTextColor(subjectColor)
                        textSize = 11.5f
                        setTypeface(typeface, Typeface.BOLD)
                        maxLines = 2
                        ellipsize = TextUtils.TruncateAt.END
                        gravity = Gravity.CENTER
                        background = pillBg
                        setPadding(dp(8), dp(6), dp(8), dp(6))
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                        setOnClickListener {
                            SessionEditorBottomSheet.newInstance(
                                sessionId = primarySession.session.id,
                                defaultDayOfWeek = primarySession.session.dayOfWeek
                            ).show(childFragmentManager, SessionEditorBottomSheet.TAG)
                        }
                    }
                    cellContainer.addView(pill)
                }

                row.addView(cellContainer)
            }

            table.addView(row)
            if (dayIndex < dayLabels.lastIndex) {
                table.addView(createHorizontalDivider(dividerColor))
            }
        }

        renderSubjectAnalysis(allSessions, totalMinutes)
    }

    private fun renderSubjectAnalysis(
        allSessions: List<StudySessionWithSubject>,
        totalWeeklyMinutes: Int
    ) {
        val container = binding.llSubjectAnalysisList
        container.removeAllViews()

        val grouped = allSessions.groupBy { it.subject?.id ?: it.session.subjectId }
        val entries = grouped.values.map { list ->
            val first = list.first()
            val name = first.subject?.name ?: "Study"
            val color = DateTimeUtils.parseColorOrDefault(first.subject?.colorCode)
            val mins = list.sumOf {
                DateTimeUtils.durationMinutesBetween24h(it.session.startTime, it.session.endTime)
            }
            Triple(name, color, list.size to mins)
        }.sortedByDescending { it.third.second }

        val denominator = totalWeeklyMinutes.coerceAtLeast(1)

        entries.forEachIndexed { index, (name, color, countAndMins) ->
            val (slotsCount, mins) = countAndMins
            val rowLayout = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (index > 0) topMargin = dp(10)
                }
            }

            val topRow = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val dot = View(requireContext()).apply {
                layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply {
                    marginEnd = dp(8)
                }
                setBackgroundResource(R.drawable.bg_tag_pill)
                backgroundTintList = ColorStateList.valueOf(color)
            }

            val tvName = TextView(requireContext()).apply {
                text = name
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                textSize = 13.5f
                setTypeface(typeface, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }

            val slotsText = resources.getQuantityString(
                R.plurals.schedule_subject_slots,
                slotsCount,
                slotsCount
            )
            val tvStats = TextView(requireContext()).apply {
                text = "$slotsText · ${DateTimeUtils.formatMinutesReadable(mins)}"
                setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                textSize = 12f
            }

            topRow.addView(dot)
            topRow.addView(tvName)
            topRow.addView(tvStats)

            val progressBar = ProgressBar(
                requireContext(),
                null,
                android.R.attr.progressBarStyleHorizontal
            ).apply {
                max = 100
                progress = ((mins * 100f) / denominator.toFloat()).toInt().coerceIn(5, 100)
                progressTintList = ColorStateList.valueOf(color)
                progressBackgroundTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(context, R.color.surface_variant)
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(6)
                ).apply {
                    topMargin = dp(5)
                }
            }

            rowLayout.addView(topRow)
            rowLayout.addView(progressBar)
            container.addView(rowLayout)
        }
    }

    private fun createHorizontalDivider(color: Int): View {
        return View(requireContext()).apply {
            layoutParams = TableRow.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(1).coerceAtLeast(1)
            )
            setBackgroundColor(color)
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private fun confirmDeleteSession(item: StudySessionWithSubject) {
        val subjectName = item.subject?.name ?: "Study Session"
        val timeRange = DateTimeUtils.formatTimeSlotRange(
            item.session.startTime,
            item.session.endTime
        )
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.delete_slot_title)
            .setMessage(getString(R.string.delete_slot_message, subjectName, timeRange))
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_delete) { _, _ ->
                deleteSession(item.session.id)
            }
            .show()
    }

    private fun deleteSession(sessionId: Long) {
        val sessionDao = AppDatabase.getInstance(requireContext().applicationContext).studySessionDao()
        viewLifecycleOwner.lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                sessionDao.deleteById(sessionId)
            }
        }
    }

    private fun chipIdForDay(day: Int): Int = when (day) {
        1 -> R.id.chipMon
        2 -> R.id.chipTue
        3 -> R.id.chipWed
        4 -> R.id.chipThu
        5 -> R.id.chipFri
        6 -> R.id.chipSat
        7 -> R.id.chipSun
        else -> R.id.chipMon
    }

    private fun dayForChipId(chipId: Int): Int = when (chipId) {
        R.id.chipMon -> 1
        R.id.chipTue -> 2
        R.id.chipWed -> 3
        R.id.chipThu -> 4
        R.id.chipFri -> 5
        R.id.chipSat -> 6
        R.id.chipSun -> 7
        else -> 1
    }

    private fun dayFullName(day: Int): String = when (day) {
        1 -> "Monday"
        2 -> "Tuesday"
        3 -> "Wednesday"
        4 -> "Thursday"
        5 -> "Friday"
        6 -> "Saturday"
        7 -> "Sunday"
        else -> "Today"
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        const val KEY_WEEKLY_TABLE_MODE = "key_weekly_table_mode"
    }
}
