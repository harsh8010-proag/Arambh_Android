package com.example.arambh.data.local.model

import androidx.room.Embedded
import androidx.room.Relation
import com.example.arambh.data.local.entity.Subject
import com.example.arambh.data.local.entity.Task

data class TaskWithSubject(
    @Embedded val task: Task,
    @Relation(
        parentColumn = "subjectId",
        entityColumn = "id"
    )
    val subject: Subject?
)
