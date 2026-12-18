package com.example.arambh.ui.tasks

import android.content.res.ColorStateList
import android.graphics.Paint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.arambh.R
import com.example.arambh.data.local.entity.TaskPriority
import com.example.arambh.data.local.model.TaskWithSubject
import com.example.arambh.databinding.ItemTaskBinding
import com.example.arambh.util.DateTimeUtils

class TaskAdapter(
    private val showActions: Boolean = true,
    private val onToggleComplete: (TaskWithSubject, Boolean) -> Unit,
    private val onEditClick: (TaskWithSubject) -> Unit,
    private val onDeleteClick: (TaskWithSubject) -> Unit
) : ListAdapter<TaskWithSubject, TaskAdapter.TaskViewHolder>(TaskDiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TaskViewHolder {
        val binding = ItemTaskBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return TaskViewHolder(binding)
    }

    override fun onBindViewHolder(holder: TaskViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class TaskViewHolder(
        private val binding: ItemTaskBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: TaskWithSubject) {
            val context = binding.root.context
            val task = item.task
            val subject = item.subject

            binding.tvTaskTitle.text = task.title
            if (task.isCompleted) {
                binding.tvTaskTitle.paintFlags =
                    binding.tvTaskTitle.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                binding.tvTaskTitle.alpha = 0.55f
            } else {
                binding.tvTaskTitle.paintFlags =
                    binding.tvTaskTitle.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
                binding.tvTaskTitle.alpha = 1.0f
            }

            val subjectColor = DateTimeUtils.parseColorOrDefault(subject?.colorCode)
            val colorTintList = ColorStateList.valueOf(subjectColor)
            binding.viewSubjectStrip.backgroundTintList = colorTintList
            binding.viewSubjectDot.backgroundTintList = colorTintList
            binding.tvSubjectName.text = subject?.name ?: "General"

            val (priorityTextColorRes, priorityBgColorRes) = when (task.priority) {
                TaskPriority.HIGH -> R.color.priority_high to R.color.priority_high_bg
                TaskPriority.MEDIUM -> R.color.priority_medium to R.color.priority_medium_bg
                TaskPriority.LOW -> R.color.priority_low to R.color.priority_low_bg
            }
            binding.tvPriorityBadge.text = task.priority.label
            binding.tvPriorityBadge.setTextColor(ContextCompat.getColor(context, priorityTextColorRes))
            binding.tvPriorityBadge.backgroundTintList =
                ColorStateList.valueOf(ContextCompat.getColor(context, priorityBgColorRes))

            val formattedDue = DateTimeUtils.formatTaskDueDateTime(task.dueDateMillis)
            binding.tvDueDate.text = "Due $formattedDue"
            val isOverdue = !task.isCompleted && task.dueDateMillis < System.currentTimeMillis()
            binding.tvDueDate.setTextColor(
                ContextCompat.getColor(
                    context,
                    if (isOverdue) R.color.priority_high else R.color.text_secondary
                )
            )

            binding.cbCompleted.setOnCheckedChangeListener(null)
            binding.cbCompleted.isChecked = task.isCompleted
            binding.cbCompleted.setOnCheckedChangeListener { _, isChecked ->
                onToggleComplete(item, isChecked)
            }

            binding.llTaskActions.visibility = if (showActions) View.VISIBLE else View.GONE
            binding.btnEditTask.setOnClickListener { onEditClick(item) }
            binding.btnDeleteTask.setOnClickListener { onDeleteClick(item) }
            binding.root.setOnClickListener { onEditClick(item) }
        }
    }

    private object TaskDiffCallback : DiffUtil.ItemCallback<TaskWithSubject>() {
        override fun areItemsTheSame(oldItem: TaskWithSubject, newItem: TaskWithSubject): Boolean {
            return oldItem.task.id == newItem.task.id
        }

        override fun areContentsTheSame(oldItem: TaskWithSubject, newItem: TaskWithSubject): Boolean {
            return oldItem == newItem
        }
    }
}
