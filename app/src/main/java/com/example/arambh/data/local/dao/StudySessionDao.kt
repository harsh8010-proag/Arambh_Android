package com.example.arambh.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.arambh.data.local.entity.StudySession
import com.example.arambh.data.local.model.StudySessionWithSubject
import kotlinx.coroutines.flow.Flow

@Dao
interface StudySessionDao {

    @Transaction
    @Query("SELECT * FROM study_sessions WHERE dayOfWeek = :dayOfWeek ORDER BY startTime ASC")
    fun observeSessionsForDay(dayOfWeek: Int): Flow<List<StudySessionWithSubject>>

    @Transaction
    @Query("SELECT * FROM study_sessions ORDER BY dayOfWeek ASC, startTime ASC")
    fun observeAllWithSubject(): Flow<List<StudySessionWithSubject>>

    @Query("SELECT * FROM study_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getById(sessionId: Long): StudySession?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: StudySession): Long

    @Update
    suspend fun update(session: StudySession)

    @Delete
    suspend fun delete(session: StudySession)

    @Query("DELETE FROM study_sessions WHERE id = :sessionId")
    suspend fun deleteById(sessionId: Long)
}
