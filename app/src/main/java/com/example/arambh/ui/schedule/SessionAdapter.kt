package com.example.arambh.ui.schedule

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.arambh.data.local.model.StudySessionWithSubject
import com.example.arambh.databinding.ItemStudySessionBinding
import com.example.arambh.util.DateTimeUtils

class SessionAdapter(
    private val onEditClick: (StudySessionWithSubject) -> Unit,
    private val onDeleteClick: (StudySessionWithSubject) -> Unit
) : ListAdapter<StudySessionWithSubject, SessionAdapter.SessionViewHolder>(SessionDiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SessionViewHolder {
        val binding = ItemStudySessionBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return SessionViewHolder(binding)
    }

    override fun onBindViewHolder(holder: SessionViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class SessionViewHolder(
        private val binding: ItemStudySessionBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: StudySessionWithSubject) {
            val session = item.session
            val subject = item.subject

            binding.tvSessionSubject.text = subject?.name ?: "Study Session"
            binding.tvSessionTimeRange.text = DateTimeUtils.formatTimeSlotRange(
                session.startTime,
                session.endTime
            )

            val colorTint = ColorStateList.valueOf(
                DateTimeUtils.parseColorOrDefault(subject?.colorCode)
            )
            binding.viewSessionStrip.backgroundTintList = colorTint
            binding.viewSessionDot.backgroundTintList = colorTint

            binding.btnEditSession.setOnClickListener { onEditClick(item) }
            binding.btnDeleteSession.setOnClickListener { onDeleteClick(item) }
            binding.root.setOnClickListener { onEditClick(item) }
        }
    }

    private object SessionDiffCallback : DiffUtil.ItemCallback<StudySessionWithSubject>() {
        override fun areItemsTheSame(
            oldItem: StudySessionWithSubject,
            newItem: StudySessionWithSubject
        ): Boolean = oldItem.session.id == newItem.session.id

        override fun areContentsTheSame(
            oldItem: StudySessionWithSubject,
            newItem: StudySessionWithSubject
        ): Boolean = oldItem == newItem
    }
}
