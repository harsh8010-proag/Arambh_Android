package com.example.arambh.ui.tasks

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.arambh.R
import com.example.arambh.data.local.AppDatabase
import com.example.arambh.data.local.model.TaskWithSubject
import com.example.arambh.databinding.FragmentTasksBinding
import com.example.arambh.notifications.ReminderScheduler
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class TasksFragment : Fragment() {

    private var _binding: FragmentTasksBinding? = null
    private val binding get() = _binding!!

    private enum class TaskFilter {
        ALL,
        PENDING,
        COMPLETED
    }

    private val selectedFilter = MutableStateFlow(TaskFilter.ALL)
    private lateinit var taskAdapter: TaskAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTasksBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupRecyclerView()
        setupFilters()
        setupFab()
        observeTasks()
    }

    private fun setupRecyclerView() {
        taskAdapter = TaskAdapter(
            showActions = true,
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
        binding.rvTasks.layoutManager = LinearLayoutManager(requireContext())
        binding.rvTasks.adapter = taskAdapter
    }

    private fun setupFilters() {
        binding.cgTaskFilter.setOnCheckedStateChangeListener { _, checkedIds ->
            val checkedId = checkedIds.firstOrNull() ?: R.id.chipAll
            selectedFilter.value = when (checkedId) {
                R.id.chipPending -> TaskFilter.PENDING
                R.id.chipCompleted -> TaskFilter.COMPLETED
                else -> TaskFilter.ALL
            }
        }
    }

    private fun setupFab() {
        binding.fabAddTask.setOnClickListener {
            TaskEditorBottomSheet.newInstance()
                .show(childFragmentManager, TaskEditorBottomSheet.TAG)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeTasks() {
        val taskDao = AppDatabase.getInstance(requireContext()).taskDao()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    taskDao.observeAllWithSubject().collect { allTasks ->
                        val pendingCount = allTasks.count { !it.task.isCompleted }
                        binding.tvTasksCount.text = getString(
                            R.string.tasks_count_format,
                            pendingCount,
                            allTasks.size
                        )
                    }
                }

                launch {
                    selectedFilter.flatMapLatest { filter ->
                        when (filter) {
                            TaskFilter.ALL -> taskDao.observeAllWithSubject()
                            TaskFilter.PENDING -> taskDao.observeByCompletionWithSubject(false)
                            TaskFilter.COMPLETED -> taskDao.observeByCompletionWithSubject(true)
                        }
                    }.collect { tasks ->
                        taskAdapter.submitList(tasks)
                        updateEmptyState(tasks.isEmpty(), selectedFilter.value)
                    }
                }
            }
        }
    }

    private fun updateEmptyState(isEmpty: Boolean, filter: TaskFilter) {
        binding.cardTasksEmpty.visibility = if (isEmpty) View.VISIBLE else View.GONE
        binding.rvTasks.visibility = if (isEmpty) View.GONE else View.VISIBLE
        if (isEmpty) {
            binding.tvTasksEmpty.setText(
                when (filter) {
                    TaskFilter.ALL -> R.string.tasks_empty_all
                    TaskFilter.PENDING -> R.string.tasks_empty_pending
                    TaskFilter.COMPLETED -> R.string.tasks_empty_completed
                }
            )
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

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
