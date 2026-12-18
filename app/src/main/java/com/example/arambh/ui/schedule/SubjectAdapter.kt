package com.example.arambh.ui.schedule

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.arambh.data.local.entity.Subject
import com.example.arambh.databinding.ItemSubjectManageBinding
import com.example.arambh.util.DateTimeUtils

class SubjectAdapter(
    private val onEditClick: (Subject) -> Unit,
    private val onDeleteClick: (Subject) -> Unit
) : ListAdapter<Subject, SubjectAdapter.SubjectViewHolder>(SubjectDiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SubjectViewHolder {
        val binding = ItemSubjectManageBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return SubjectViewHolder(binding)
    }

    override fun onBindViewHolder(holder: SubjectViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class SubjectViewHolder(
        private val binding: ItemSubjectManageBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(subject: Subject) {
            binding.tvSubjectTitle.text = subject.name
            val color = DateTimeUtils.parseColorOrDefault(subject.colorCode)
            binding.viewSubjectColorDot.backgroundTintList = ColorStateList.valueOf(color)

            binding.btnEditSubject.setOnClickListener { onEditClick(subject) }
            binding.btnDeleteSubject.setOnClickListener { onDeleteClick(subject) }
            binding.root.setOnClickListener { onEditClick(subject) }
        }
    }

    private object SubjectDiffCallback : DiffUtil.ItemCallback<Subject>() {
        override fun areItemsTheSame(oldItem: Subject, newItem: Subject): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: Subject, newItem: Subject): Boolean {
            return oldItem == newItem
        }
    }
}
