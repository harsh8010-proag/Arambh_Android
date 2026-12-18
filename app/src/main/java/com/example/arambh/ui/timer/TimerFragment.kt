package com.example.arambh.ui.timer

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.widget.TooltipCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.arambh.R
import com.example.arambh.data.local.AppDatabase
import com.example.arambh.data.local.entity.Subject
import com.example.arambh.databinding.FragmentTimerBinding
import com.example.arambh.notifications.NotificationHelper
import com.example.arambh.notifications.ReminderScheduler
import com.example.arambh.notifications.TimerAlarmService
import com.example.arambh.util.ActiveTimerState
import com.example.arambh.util.DateTimeUtils
import com.example.arambh.util.FocusStatsPrefs
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.launch

class TimerFragment : Fragment() {

    private var _binding: FragmentTimerBinding? = null
    private val binding get() = _binding!!

    private var subjects: List<Subject> = emptyList()
    private var selectedSubjectName: String? = null

    private var isFocusMode: Boolean = true
    private var isRunning: Boolean = false
    private var selectedMinutes: Int = 25
    private var totalDurationMillis: Long = 25L * 60_000L
    private var remainingMillis: Long = 25L * 60_000L
    private var activeSessionId: String? = null
    private var countDownTimer: CountDownTimer? = null

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        updatePermissionBanner()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTimerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        selectedMinutes = FocusStatsPrefs.getPreferredFocusMinutes(requireContext())
        totalDurationMillis = selectedMinutes * 60_000L
        remainingMillis = totalDurationMillis

        setupModeToggle()
        setupDurationPresets()
        setupControls()
        observeSubjects()
        restoreTimerStateIfAny()
        updatePermissionBanner()
        refreshDailyStatsCard()
        updateTimerUi()
    }

    private fun setupModeToggle() {
        binding.cgTimerMode.setOnCheckedStateChangeListener { _, checkedIds ->
            val checkedId = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            val wantFocus = checkedId == R.id.chipFocusMode
            if (wantFocus != isFocusMode) {
                switchMode(wantFocus)
            }
        }
    }

    private fun setupDurationPresets() {
        refreshPresetChipLabels()
        selectMatchingPresetChip(selectedMinutes)

        binding.chipPreset1.setOnClickListener {
            val mins = if (isFocusMode) FOCUS_PRESETS[0] else BREAK_PRESETS[0]
            applyDurationSelection(mins)
        }
        binding.chipPreset2.setOnClickListener {
            val mins = if (isFocusMode) FOCUS_PRESETS[1] else BREAK_PRESETS[1]
            applyDurationSelection(mins)
        }
        binding.chipPreset3.setOnClickListener {
            val mins = if (isFocusMode) FOCUS_PRESETS[2] else BREAK_PRESETS[2]
            applyDurationSelection(mins)
        }
        binding.chipPreset4.setOnClickListener {
            if (isFocusMode) {
                applyDurationSelection(FOCUS_PRESETS[3])
            }
        }
        binding.chipPresetCustom.setOnClickListener {
            if (isRunning) {
                Toast.makeText(requireContext(), R.string.timer_pause_to_change, Toast.LENGTH_SHORT)
                    .show()
                selectMatchingPresetChip(selectedMinutes)
            } else {
                showCustomDurationDialog()
            }
        }

        binding.tvTimerCountdown.setOnClickListener {
            if (!isRunning) {
                showCustomDurationDialog()
            }
        }
    }

    private fun refreshPresetChipLabels() {
        if (_binding == null) return
        if (isFocusMode) {
            binding.chipPreset1.setText(R.string.preset_10m)
            binding.chipPreset2.setText(R.string.preset_25m)
            binding.chipPreset3.setText(R.string.preset_30m)
            binding.chipPreset4.setText(R.string.preset_1h)
            binding.chipPreset4.visibility = View.VISIBLE
        } else {
            binding.chipPreset1.setText(R.string.preset_5m)
            binding.chipPreset2.setText(R.string.preset_10m)
            binding.chipPreset3.setText(R.string.preset_15m)
            binding.chipPreset4.visibility = View.GONE
        }
    }

    private fun selectMatchingPresetChip(minutes: Int) {
        if (_binding == null) return
        val presets = if (isFocusMode) FOCUS_PRESETS else BREAK_PRESETS
        val chipId = when (presets.indexOf(minutes)) {
            0 -> R.id.chipPreset1
            1 -> R.id.chipPreset2
            2 -> R.id.chipPreset3
            3 -> if (isFocusMode) R.id.chipPreset4 else R.id.chipPresetCustom
            else -> R.id.chipPresetCustom
        }
        binding.cgDurationPresets.check(chipId)
        binding.chipPresetCustom.text = if (chipId == R.id.chipPresetCustom) {
            getString(R.string.preset_custom_value, DateTimeUtils.formatMinutesReadable(minutes))
        } else {
            getString(R.string.preset_custom)
        }
    }

    private fun applyDurationSelection(minutes: Int) {
        if (isRunning) {
            Toast.makeText(requireContext(), R.string.timer_pause_to_change, Toast.LENGTH_SHORT)
                .show()
            selectMatchingPresetChip(selectedMinutes)
            return
        }

        cancelCountDown()
        ReminderScheduler.cancelFocusTimerAlarm(requireContext().applicationContext)
        FocusStatsPrefs.clearActiveTimerState(requireContext().applicationContext)

        selectedMinutes = minutes.coerceIn(1, MAX_CUSTOM_MINUTES)
        if (isFocusMode) {
            FocusStatsPrefs.setPreferredFocusMinutes(requireContext(), selectedMinutes)
        } else {
            FocusStatsPrefs.setPreferredBreakMinutes(requireContext(), selectedMinutes)
        }

        totalDurationMillis = selectedMinutes * 60_000L
        remainingMillis = totalDurationMillis
        activeSessionId = null
        selectMatchingPresetChip(selectedMinutes)
        updateTimerUi()
    }

    private fun showCustomDurationDialog() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_custom_timer, null)
        val etHours = dialogView.findViewById<TextInputEditText>(R.id.etCustomHours)
        val etMinutes = dialogView.findViewById<TextInputEditText>(R.id.etCustomMinutes)
        val tvError = dialogView.findViewById<TextView>(R.id.tvCustomTimerError)

        val currentHours = selectedMinutes / 60
        val currentMins = selectedMinutes % 60
        etHours.setText(currentHours.toString())
        etMinutes.setText(currentMins.toString())
        etMinutes.requestFocus()

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.custom_timer_title)
            .setView(dialogView)
            .setNegativeButton(R.string.btn_cancel) { _, _ ->
                selectMatchingPresetChip(selectedMinutes)
            }
            .setPositiveButton(R.string.btn_apply, null)
            .create()

        dialog.setOnCancelListener {
            selectMatchingPresetChip(selectedMinutes)
        }

        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val hours = etHours.text?.toString()?.trim()?.toIntOrNull() ?: 0
                val mins = etMinutes.text?.toString()?.trim()?.toIntOrNull() ?: 0
                val totalMins = hours * 60 + mins

                if (totalMins < 1 || totalMins > MAX_CUSTOM_MINUTES) {
                    tvError.text = getString(R.string.error_invalid_duration)
                    tvError.visibility = View.VISIBLE
                    return@setOnClickListener
                }

                tvError.visibility = View.GONE
                applyDurationSelection(totalMins)
                dialog.dismiss()
            }
        }

        dialog.show()
    }

    private fun setupControls() {
        binding.btnTimerStartPause.setOnClickListener {
            if (isRunning) {
                pauseTimer()
            } else {
                startTimer()
            }
        }

        binding.btnTimerReset.setOnClickListener {
            resetTimer()
        }

        binding.btnLogCompletedMinutes.setOnClickListener {
            logElapsedFocusMinutes()
        }

        TooltipCompat.setTooltipText(
            binding.btnFocusHistory,
            getString(R.string.btn_focus_history)
        )
        binding.btnFocusHistory.setOnClickListener {
            FocusHistoryBottomSheet.newInstance()
                .show(childFragmentManager, FocusHistoryBottomSheet.TAG)
        }

        binding.cardDailyFocusLog.setOnClickListener {
            FocusHistoryBottomSheet.newInstance()
                .show(childFragmentManager, FocusHistoryBottomSheet.TAG)
        }

        binding.btnEnableTimerPermissions.setOnClickListener {
            requestMissingPermissions()
        }
    }

    private fun requestMissingPermissions() {
        val ctx = requireContext()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !NotificationHelper.hasNotificationPermission(ctx)
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }

        if (!ReminderScheduler.hasExactAlarmPermission(ctx)) {
            ReminderScheduler.buildExactAlarmSettingsIntent(ctx)?.let { intent ->
                startActivity(intent)
            }
        }
    }

    private fun updatePermissionBanner() {
        if (_binding == null) return
        val ctx = requireContext()
        val missingNotification = !NotificationHelper.hasNotificationPermission(ctx)
        val missingExactAlarm = !ReminderScheduler.hasExactAlarmPermission(ctx)

        if (missingNotification || missingExactAlarm) {
            binding.cardTimerPermissionBanner.visibility = View.VISIBLE
            binding.tvPermissionBannerTitle.setText(
                if (missingNotification) R.string.timer_permission_notif_title
                else R.string.timer_permission_alarm_title
            )
            binding.tvPermissionBannerBody.setText(
                if (missingNotification) R.string.timer_permission_banner_body
                else R.string.timer_permission_alarm_body
            )
        } else {
            binding.cardTimerPermissionBanner.visibility = View.GONE
        }
    }

    private fun observeSubjects() {
        val subjectDao = AppDatabase.getInstance(requireContext()).subjectDao()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                subjectDao.observeAll().collect { loadedSubjects ->
                    subjects = loadedSubjects
                    val names = loadedSubjects.map { it.name }
                    val adapter = ArrayAdapter(
                        requireContext(),
                        android.R.layout.simple_dropdown_item_1line,
                        names
                    )
                    binding.actvTimerSubject.setAdapter(adapter)
                    binding.actvTimerSubject.setOnItemClickListener { _, _, position, _ ->
                        selectedSubjectName = subjects.getOrNull(position)?.name
                    }

                    if (names.isNotEmpty()) {
                        val currentStillExists = selectedSubjectName != null &&
                            names.contains(selectedSubjectName)
                        if (!currentStillExists) {
                            selectedSubjectName = names.first()
                        }
                        binding.actvTimerSubject.setText(selectedSubjectName, false)
                    } else {
                        selectedSubjectName = null
                        binding.actvTimerSubject.setText("", false)
                    }
                }
            }
        }
    }

    fun startQuickBreakFromDialog() {
        if (_binding == null) return
        binding.cgTimerMode.check(R.id.chipBreakMode)
        if (isFocusMode) {
            switchMode(focusMode = false)
        }
        applyDurationSelection(5)
        startTimer()
    }

    private fun switchMode(focusMode: Boolean) {
        cancelCountDown()
        val appContext = requireContext().applicationContext
        ReminderScheduler.cancelFocusTimerAlarm(appContext)
        FocusStatsPrefs.clearActiveTimerState(appContext)

        isFocusMode = focusMode
        isRunning = false
        selectedMinutes = if (focusMode) {
            FocusStatsPrefs.getPreferredFocusMinutes(requireContext())
        } else {
            FocusStatsPrefs.getPreferredBreakMinutes(requireContext())
        }
        totalDurationMillis = selectedMinutes * 60_000L
        remainingMillis = totalDurationMillis
        activeSessionId = null

        refreshPresetChipLabels()
        selectMatchingPresetChip(selectedMinutes)
        binding.btnLogCompletedMinutes.visibility = if (focusMode) View.VISIBLE else View.GONE
        updateTimerUi()
    }

    private fun startTimer() {
        val ctx = requireContext()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !NotificationHelper.hasNotificationPermission(ctx)
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        if (remainingMillis <= 0L) {
            remainingMillis = totalDurationMillis
        }

        val sessionId = activeSessionId ?: "${System.currentTimeMillis()}"
        activeSessionId = sessionId
        val durationMinutes = (totalDurationMillis / 60_000L).toInt().coerceAtLeast(1)
        val endWallClockMillis = System.currentTimeMillis() + remainingMillis

        val appContext = ctx.applicationContext
        FocusStatsPrefs.saveActiveTimerState(
            appContext,
            ActiveTimerState(
                isRunning = true,
                isFocusMode = isFocusMode,
                totalDurationMillis = totalDurationMillis,
                endWallClockMillis = endWallClockMillis,
                pausedRemainingMillis = remainingMillis,
                subjectName = selectedSubjectName,
                sessionId = sessionId
            )
        )

        ReminderScheduler.scheduleFocusTimerAlarm(
            context = appContext,
            sessionId = sessionId,
            durationMinutes = durationMinutes,
            isFocusMode = isFocusMode,
            subjectName = selectedSubjectName,
            triggerAtMillis = endWallClockMillis
        )

        startCountDownLoop()
    }

    private fun startCountDownLoop() {
        cancelCountDown()
        isRunning = true
        updateTimerUi()

        countDownTimer = object : CountDownTimer(remainingMillis, TICK_INTERVAL_MILLIS) {
            override fun onTick(millisUntilFinished: Long) {
                remainingMillis = millisUntilFinished
                if (_binding != null) {
                    updateTimerUi()
                }
            }

            override fun onFinish() {
                handleTimerFinishedInForeground()
            }
        }.start()
    }

    private fun handleTimerFinishedInForeground() {
        remainingMillis = 0L
        isRunning = false
        val appContext = requireContext().applicationContext
        val completedMinutes = (totalDurationMillis / 60_000L).toInt().coerceAtLeast(1)
        val sessionId = activeSessionId ?: "${System.currentTimeMillis()}"

        ReminderScheduler.cancelFocusTimerAlarm(appContext)
        FocusStatsPrefs.clearActiveTimerState(appContext)

        if (isFocusMode) {
            FocusStatsPrefs.addFocusMinutes(
                context = appContext,
                minutesToAdd = completedMinutes,
                subjectName = selectedSubjectName,
                sessionId = sessionId
            )
        }

        TimerAlarmService.triggerAlarm(
            context = appContext,
            sessionId = sessionId,
            durationMinutes = completedMinutes,
            isFocusMode = isFocusMode,
            subjectName = selectedSubjectName
        )

        activeSessionId = null
        if (_binding != null) {
            refreshDailyStatsCard()
            updateTimerUi(completed = true)
        }
    }

    private fun pauseTimer() {
        cancelCountDown()
        isRunning = false
        val appContext = requireContext().applicationContext
        ReminderScheduler.cancelFocusTimerAlarm(appContext)
        FocusStatsPrefs.saveActiveTimerState(
            appContext,
            ActiveTimerState(
                isRunning = false,
                isFocusMode = isFocusMode,
                totalDurationMillis = totalDurationMillis,
                endWallClockMillis = 0L,
                pausedRemainingMillis = remainingMillis,
                subjectName = selectedSubjectName,
                sessionId = activeSessionId
            )
        )
        updateTimerUi()
    }

    private fun resetTimer() {
        cancelCountDown()
        val appContext = requireContext().applicationContext
        ReminderScheduler.cancelFocusTimerAlarm(appContext)
        TimerAlarmService.stopAlarm(appContext)
        FocusStatsPrefs.clearActiveTimerState(appContext)

        isRunning = false
        activeSessionId = null
        remainingMillis = totalDurationMillis
        updateTimerUi()
    }

    private fun restoreTimerStateIfAny() {
        val saved = FocusStatsPrefs.getActiveTimerState(requireContext())
        if (saved == null) {
            if (isRunning) {
                cancelCountDown()
                isRunning = false
                remainingMillis = 0L
                activeSessionId = null
                updateTimerUi(completed = true)
            }
            return
        }

        isFocusMode = saved.isFocusMode
        binding.cgTimerMode.check(if (isFocusMode) R.id.chipFocusMode else R.id.chipBreakMode)
        binding.btnLogCompletedMinutes.visibility = if (isFocusMode) View.VISIBLE else View.GONE

        totalDurationMillis = saved.totalDurationMillis
        selectedMinutes = (totalDurationMillis / 60_000L).toInt().coerceAtLeast(1)
        activeSessionId = saved.sessionId
        if (!saved.subjectName.isNullOrBlank()) {
            selectedSubjectName = saved.subjectName
        }

        refreshPresetChipLabels()
        selectMatchingPresetChip(selectedMinutes)

        if (saved.isRunning) {
            val left = saved.endWallClockMillis - System.currentTimeMillis()
            if (left > 0L) {
                remainingMillis = left
                startCountDownLoop()
            } else {
                // Already finished while backgrounded; ensure stats & UI reflect completion.
                cancelCountDown()
                isRunning = false
                remainingMillis = 0L
                val completedMinutes = (totalDurationMillis / 60_000L).toInt().coerceAtLeast(1)
                if (isFocusMode) {
                    FocusStatsPrefs.addFocusMinutes(
                        context = requireContext().applicationContext,
                        minutesToAdd = completedMinutes,
                        subjectName = selectedSubjectName,
                        sessionId = saved.sessionId
                    )
                }
                FocusStatsPrefs.clearActiveTimerState(requireContext().applicationContext)
                updateTimerUi(completed = true)
            }
        } else {
            isRunning = false
            remainingMillis = saved.pausedRemainingMillis.coerceIn(0L, totalDurationMillis)
            updateTimerUi()
        }
    }

    private fun logElapsedFocusMinutes() {
        if (!isFocusMode) return

        val elapsedMillis = totalDurationMillis - remainingMillis
        val elapsedMinutes = (elapsedMillis / 60_000L).toInt()
        if (elapsedMinutes < 1) {
            Toast.makeText(
                requireContext(),
                R.string.timer_log_min_requirement,
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        FocusStatsPrefs.addFocusMinutes(
            context = requireContext().applicationContext,
            minutesToAdd = elapsedMinutes,
            subjectName = selectedSubjectName
        )
        refreshDailyStatsCard()
        Toast.makeText(
            requireContext(),
            getString(
                R.string.timer_logged_toast,
                elapsedMinutes,
                selectedSubjectName ?: getString(R.string.app_name)
            ),
            Toast.LENGTH_SHORT
        ).show()
        resetTimer()
    }

    private fun refreshDailyStatsCard() {
        if (_binding == null) return
        val summary = FocusStatsPrefs.getHistorySummary(requireContext())
        binding.tvTodayFocusMinutes.text = getString(
            R.string.timer_today_focus_format,
            summary.todayMinutes
        )
        binding.tvYesterdayFocusMinutes.text = getString(
            R.string.timer_yesterday_streak_format,
            summary.yesterdayMinutes,
            summary.currentStreakDays
        )
        val todayRecord = summary.last7Days.lastOrNull()
        val lastSubject = todayRecord?.lastSubject
        binding.tvLastStudiedSubject.text = if (lastSubject.isNullOrBlank()) {
            getString(R.string.timer_last_subject_none)
        } else {
            getString(R.string.timer_last_subject_format, lastSubject)
        }
    }

    private fun updateTimerUi(completed: Boolean = false) {
        if (_binding == null) return
        binding.tvTimerCountdown.text = DateTimeUtils.formatCountdown(remainingMillis)

        val progress = if (totalDurationMillis > 0L) {
            ((remainingMillis * PROGRESS_MAX) / totalDurationMillis).toInt().coerceIn(0, PROGRESS_MAX)
        } else {
            0
        }
        binding.pbCircularTimer.progress = progress

        binding.btnTimerStartPause.setText(
            when {
                isRunning -> R.string.btn_pause
                remainingMillis in 1 until totalDurationMillis -> R.string.btn_resume
                else -> R.string.btn_start
            }
        )

        binding.tvTimerStatus.setText(
            when {
                completed -> R.string.timer_status_completed
                isRunning && isFocusMode -> R.string.timer_status_running
                isRunning && !isFocusMode -> R.string.timer_status_break_running
                !isRunning && remainingMillis in 1 until totalDurationMillis -> R.string.timer_status_paused
                isFocusMode -> R.string.timer_status_ready
                else -> R.string.timer_status_break_ready
            }
        )

        binding.tvTapToEditTime.visibility = if (isRunning) View.INVISIBLE else View.VISIBLE
    }

    private fun cancelCountDown() {
        countDownTimer?.cancel()
        countDownTimer = null
    }

    override fun onResume() {
        super.onResume()
        updatePermissionBanner()
        restoreTimerStateIfAny()
        refreshDailyStatsCard()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && _binding != null) {
            updatePermissionBanner()
            restoreTimerStateIfAny()
            refreshDailyStatsCard()
        }
    }

    override fun onDestroyView() {
        cancelCountDown()
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        val FOCUS_PRESETS = listOf(10, 25, 30, 60)
        val BREAK_PRESETS = listOf(5, 10, 15)
        const val MAX_CUSTOM_MINUTES = 720
        const val TICK_INTERVAL_MILLIS = 250L
        const val PROGRESS_MAX = 1000
    }
}
