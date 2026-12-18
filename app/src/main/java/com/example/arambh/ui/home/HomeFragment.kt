package com.example.arambh.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.arambh.MainActivity
import com.example.arambh.R
import com.example.arambh.data.local.AppDatabase
import com.example.arambh.data.local.model.TaskWithSubject
import com.example.arambh.databinding.FragmentHomeBinding
import com.example.arambh.notifications.ReminderScheduler
import com.example.arambh.ui.tasks.TaskAdapter
import com.example.arambh.ui.tasks.TaskEditorBottomSheet
import com.example.arambh.util.DateTimeUtils
import com.example.arambh.util.FocusStatsPrefs
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private lateinit var todaySessionAdapter: TodaySessionAdapter
    private lateinit var urgentTaskAdapter: TaskAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        refreshCompanionAndDate()
        setupRecyclerViews()
        setupActions()
        observeDashboardData()
    }

    private fun refreshCompanionAndDate() {
        if (_binding == null) return
        binding.tvHomeDate.text = DateTimeUtils.formatDashboardDate()

        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val greetingRes = when (hour) {
            in 5..11 -> R.string.home_greeting_morning
            in 12..16 -> R.string.home_greeting_afternoon
            in 17..21 -> R.string.home_greeting_evening
            else -> R.string.home_greeting_night
        }
        binding.tvHomeGreeting.setText(greetingRes)

        val quotes = listOf(
            R.string.home_quote_1,
            R.string.home_quote_2,
            R.string.home_quote_3,
            R.string.home_quote_4
        )
        val dayIndex = Calendar.getInstance().get(Calendar.DAY_OF_YEAR) % quotes.size
        binding.tvHomeStudyQuote.setText(quotes[dayIndex])

        val todayMinutes = FocusStatsPrefs.getTodayStats(requireContext()).minutes
        binding.tvHomeFocusPill.text = getString(
            R.string.home_today_focus_pill,
            DateTimeUtils.formatMinutesReadable(todayMinutes)
        )
    }

    private fun setupRecyclerViews() {
        todaySessionAdapter = TodaySessionAdapter()
        binding.rvTodaySessions.layoutManager = LinearLayoutManager(requireContext())
        binding.rvTodaySessions.adapter = todaySessionAdapter

        urgentTaskAdapter = TaskAdapter(
            showActions = false,
            onToggleComplete = { item, isCompleted ->
                toggleTaskCompletion(item, isCompleted)
            },
            onEditClick = { item ->
                TaskEditorBottomSheet.newInstance(item.task.id)
                    .show(childFragmentManager, TaskEditorBottomSheet.TAG)
            },
            onDeleteClick = { item ->
                confirmDeleteTask(item)
            }
        )
        binding.rvUrgentDeadlines.layoutManager = LinearLayoutManager(requireContext())
        binding.rvUrgentDeadlines.adapter = urgentTaskAdapter
    }

    private fun setupActions() {
        binding.fabHomeAddTask.setOnClickListener {
            TaskEditorBottomSheet.newInstance()
                .show(childFragmentManager, TaskEditorBottomSheet.TAG)
        }

        binding.btnHomeQuickFocus.setOnClickListener {
            (activity as? MainActivity)?.openTab(R.id.nav_timer)
        }
    }

    private fun observeDashboardData() {
        val db = AppDatabase.getInstance(requireContext())
        val todayDayOfWeek = DateTimeUtils.currentDayOfWeekOneToSeven()
        val urgentCutoffMillis = DateTimeUtils.urgentDeadlineCutoffMillis()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    db.taskDao().observeAllWithSubject().collect { tasks ->
                        val total = tasks.size
                        val completed = tasks.count { it.task.isCompleted }
                        binding.tvTasksCompletedSummary.text = getString(
                            R.string.home_tasks_completed_format,
                            completed,
                            total
                        )
                        val progressPercent = if (total == 0) 0 else (completed * 100) / total
                        binding.pbTasksProgress.progress = progressPercent
                    }
                }

                launch {
                    db.studySessionDao().observeSessionsForDay(todayDayOfWeek).collect { sessions ->
                        todaySessionAdapter.submitList(sessions)
                        val isEmpty = sessions.isEmpty()
                        binding.cardTodaySessionsEmpty.visibility =
                            if (isEmpty) View.VISIBLE else View.GONE
                        binding.rvTodaySessions.visibility =
                            if (isEmpty) View.GONE else View.VISIBLE
                    }
                }

                launch {
                    db.taskDao().observeUrgentPendingTasks(urgentCutoffMillis).collect { urgent ->
                        urgentTaskAdapter.submitList(urgent)
                        val isEmpty = urgent.isEmpty()
                        binding.cardUrgentDeadlinesEmpty.visibility =
                            if (isEmpty) View.VISIBLE else View.GONE
                        binding.rvUrgentDeadlines.visibility =
                            if (isEmpty) View.GONE else View.VISIBLE
                    }
                }
            }
        }
    }

    private fun toggleTaskCompletion(item: TaskWithSubject, isCompleted: Boolean) {
        val appContext = requireContext().applicationContext
        val taskDao = AppDatabase.getInstance(appContext).taskDao()

        viewLifecycleOwner.lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                taskDao.updateCompletion(item.task.id, isCompleted)
            }
            if (isCompleted) {
                ReminderScheduler.cancelTaskReminder(appContext, item.task.id)
            }
        }
    }

    private fun confirmDeleteTask(item: TaskWithSubject) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.delete_task_title)
            .setMessage(getString(R.string.delete_task_message, item.task.title))
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_delete) { _, _ ->
                deleteTask(item)
            }
            .show()
    }

    private fun deleteTask(item: TaskWithSubject) {
        val appContext = requireContext().applicationContext
        val taskDao = AppDatabase.getInstance(appContext).taskDao()

        viewLifecycleOwner.lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                taskDao.deleteById(item.task.id)
            }
            ReminderScheduler.cancelTaskReminder(appContext, item.task.id)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshCompanionAndDate()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden) {
            refreshCompanionAndDate()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
