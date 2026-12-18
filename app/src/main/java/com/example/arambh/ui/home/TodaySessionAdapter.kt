package com.example.arambh.ui.home

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.arambh.data.local.model.StudySessionWithSubject
import com.example.arambh.databinding.ItemTodaySessionBinding
import com.example.arambh.util.DateTimeUtils

class TodaySessionAdapter :
    ListAdapter<StudySessionWithSubject, TodaySessionAdapter.SessionViewHolder>(SessionDiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SessionViewHolder {
        val binding = ItemTodaySessionBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return SessionViewHolder(binding)
    }

    override fun onBindViewHolder(holder: SessionViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    class SessionViewHolder(
        private val binding: ItemTodaySessionBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: StudySessionWithSubject) {
            val session = item.session
            val subject = item.subject

            binding.tvSessionSubject.text = subject?.name ?: "Study Session"
            binding.tvSessionTime.text = DateTimeUtils.formatTimeSlotRange(
                session.startTime,
                session.endTime
            )

            val color = DateTimeUtils.parseColorOrDefault(subject?.colorCode)
            binding.viewSessionColor.backgroundTintList = ColorStateList.valueOf(color)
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
