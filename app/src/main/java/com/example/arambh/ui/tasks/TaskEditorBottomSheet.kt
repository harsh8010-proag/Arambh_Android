package com.example.arambh.ui.tasks

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.example.arambh.R
import com.example.arambh.data.local.AppDatabase
import com.example.arambh.data.local.entity.Subject
import com.example.arambh.data.local.entity.Task
import com.example.arambh.data.local.entity.TaskPriority
import com.example.arambh.databinding.DialogTaskEditorBinding
import com.example.arambh.notifications.NotificationHelper
import com.example.arambh.notifications.ReminderScheduler
import com.example.arambh.util.DateTimeUtils
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

class TaskEditorBottomSheet : BottomSheetDialogFragment() {

    private var _binding: DialogTaskEditorBinding? = null
    private val binding get() = _binding!!

    private var subjects: List<Subject> = emptyList()
    private var selectedSubjectIndex: Int = 0
    private var editingTask: Task? = null

    private val dueCalendar: Calendar = Calendar.getInstance().apply {
        add(Calendar.HOUR_OF_DAY, 1)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted && _binding != null) {
            binding.switchReminder.isChecked = false
            Toast.makeText(
                requireContext(),
                R.string.reminder_permission_denied,
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = DialogTaskEditorBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        updateDateTimeButtons()
        setupListeners()
        loadInitialData()
    }

    private fun setupListeners() {
        binding.btnPickDate.setOnClickListener { showDatePicker() }
        binding.btnPickTime.setOnClickListener { showTimePicker() }
        binding.btnCancel.setOnClickListener { dismiss() }
        binding.btnSaveTask.setOnClickListener { saveTask() }

        binding.switchReminder.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !NotificationHelper.hasNotificationPermission(requireContext())
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun loadInitialData() {
        val taskId = arguments?.getLong(ARG_TASK_ID, -1L)?.takeIf { it > 0L }
        val db = AppDatabase.getInstance(requireContext())

        viewLifecycleOwner.lifecycleScope.launch {
            val loadedSubjects = withContext(Dispatchers.IO) {
                db.subjectDao().getAll()
            }
            val loadedTask = if (taskId != null) {
                withContext(Dispatchers.IO) { db.taskDao().getById(taskId) }
            } else {
                null
            }

            if (_binding == null) return@launch

            subjects = loadedSubjects
            editingTask = loadedTask

            val subjectNames = subjects.map { it.name }
            val adapter = ArrayAdapter(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                subjectNames
            )
            binding.actvSubject.setAdapter(adapter)
            binding.actvSubject.setOnItemClickListener { _, _, position, _ ->
                selectedSubjectIndex = position
            }

            if (loadedTask != null) {
                binding.tvEditorTitle.setText(R.string.edit_task)
                binding.btnSaveTask.setText(R.string.btn_update_task)
                binding.etTaskTitle.setText(loadedTask.title)

                dueCalendar.timeInMillis = loadedTask.dueDateMillis
                updateDateTimeButtons()

                val priorityChipId = when (loadedTask.priority) {
                    TaskPriority.HIGH -> R.id.chipPriorityHigh
                    TaskPriority.MEDIUM -> R.id.chipPriorityMedium
                    TaskPriority.LOW -> R.id.chipPriorityLow
                }
                binding.cgPriority.check(priorityChipId)

                val matchedIndex = subjects.indexOfFirst { it.id == loadedTask.subjectId }
                selectedSubjectIndex = if (matchedIndex >= 0) matchedIndex else 0
                binding.switchReminder.isChecked =
                    ReminderScheduler.hasScheduledReminder(requireContext(), loadedTask.id)
            } else {
                selectedSubjectIndex = 0
            }

            if (subjects.isNotEmpty()) {
                binding.actvSubject.setText(subjects[selectedSubjectIndex].name, false)
            }
        }
    }

    private fun showDatePicker() {
        DatePickerDialog(
            requireContext(),
            { _, year, month, dayOfMonth ->
                dueCalendar.set(Calendar.YEAR, year)
                dueCalendar.set(Calendar.MONTH, month)
                dueCalendar.set(Calendar.DAY_OF_MONTH, dayOfMonth)
                updateDateTimeButtons()
            },
            dueCalendar.get(Calendar.YEAR),
            dueCalendar.get(Calendar.MONTH),
            dueCalendar.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    private fun showTimePicker() {
        TimePickerDialog(
            requireContext(),
            { _, hourOfDay, minute ->
                dueCalendar.set(Calendar.HOUR_OF_DAY, hourOfDay)
                dueCalendar.set(Calendar.MINUTE, minute)
                dueCalendar.set(Calendar.SECOND, 0)
                dueCalendar.set(Calendar.MILLISECOND, 0)
                updateDateTimeButtons()
            },
            dueCalendar.get(Calendar.HOUR_OF_DAY),
            dueCalendar.get(Calendar.MINUTE),
            false
        ).show()
    }

    private fun updateDateTimeButtons() {
        binding.btnPickDate.text = DateTimeUtils.formatDateOnly(dueCalendar.timeInMillis)
        binding.btnPickTime.text = DateTimeUtils.formatTimeOnly(dueCalendar.timeInMillis)
    }

    private fun saveTask() {
        val title = binding.etTaskTitle.text?.toString()?.trim().orEmpty()
        if (title.isEmpty()) {
            binding.tilTaskTitle.error = getString(R.string.error_task_title_required)
            return
        }
        binding.tilTaskTitle.error = null

        val selectedSubject = subjects.getOrNull(selectedSubjectIndex) ?: return

        val priority = when (binding.cgPriority.checkedChipId) {
            R.id.chipPriorityHigh -> TaskPriority.HIGH
            R.id.chipPriorityLow -> TaskPriority.LOW
            else -> TaskPriority.MEDIUM
        }

        val dueMillis = dueCalendar.timeInMillis
        val wantsReminder = binding.switchReminder.isChecked
        val existing = editingTask
        val appContext = requireContext().applicationContext
        val db = AppDatabase.getInstance(appContext)

        viewLifecycleOwner.lifecycleScope.launch {
            val savedTaskId = withContext(Dispatchers.IO) {
                if (existing == null) {
                    db.taskDao().insert(
                        Task(
                            title = title,
                            subjectId = selectedSubject.id,
                            dueDateMillis = dueMillis,
                            priority = priority,
                            isCompleted = false
                        )
                    )
                } else {
                    db.taskDao().update(
                        existing.copy(
                            title = title,
                            subjectId = selectedSubject.id,
                            dueDateMillis = dueMillis,
                            priority = priority
                        )
                    )
                    existing.id
                }
            }

            if (wantsReminder && existing?.isCompleted != true) {
                val scheduled = ReminderScheduler.scheduleTaskReminder(
                    context = appContext,
                    taskId = savedTaskId,
                    taskTitle = title,
                    subjectName = selectedSubject.name,
                    triggerAtMillis = dueMillis
                )
                if (!scheduled && isAdded) {
                    Toast.makeText(
                        requireContext(),
                        R.string.reminder_past_time_warning,
                        Toast.LENGTH_SHORT
                    ).show()
                } else if (scheduled && isAdded && !ReminderScheduler.hasExactAlarmPermission(appContext)) {
                    Toast.makeText(
                        requireContext(),
                        R.string.reminder_exact_alarm_recommended,
                        Toast.LENGTH_LONG
                    ).show()
                    ReminderScheduler.buildExactAlarmSettingsIntent(requireContext())?.let { intent ->
                        startActivity(intent)
                    }
                }
            } else {
                ReminderScheduler.cancelTaskReminder(appContext, savedTaskId)
            }

            if (isAdded) dismiss()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "TaskEditorBottomSheet"
        private const val ARG_TASK_ID = "arg_task_id"

        fun newInstance(taskId: Long? = null): TaskEditorBottomSheet {
            return TaskEditorBottomSheet().apply {
                if (taskId != null) {
                    arguments = Bundle().apply { putLong(ARG_TASK_ID, taskId) }
                }
            }
        }
    }
}
