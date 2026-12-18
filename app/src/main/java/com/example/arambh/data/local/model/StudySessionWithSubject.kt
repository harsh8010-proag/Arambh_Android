package com.example.arambh.data.local.model

import androidx.room.Embedded
import androidx.room.Relation
import com.example.arambh.data.local.entity.StudySession
import com.example.arambh.data.local.entity.Subject

data class StudySessionWithSubject(
    @Embedded val session: StudySession,
    @Relation(
        parentColumn = "subjectId",
        entityColumn = "id"
    )
    val subject: Subject?
)
