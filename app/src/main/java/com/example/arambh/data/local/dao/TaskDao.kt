package com.example.arambh.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.arambh.data.local.entity.Task
import com.example.arambh.data.local.model.TaskWithSubject
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {

    @Transaction
    @Query("SELECT * FROM tasks ORDER BY isCompleted ASC, priority DESC, dueDateMillis ASC")
    fun observeAllWithSubject(): Flow<List<TaskWithSubject>>

    @Transaction
    @Query("SELECT * FROM tasks WHERE isCompleted = :isCompleted ORDER BY priority DESC, dueDateMillis ASC")
    fun observeByCompletionWithSubject(isCompleted: Boolean): Flow<List<TaskWithSubject>>

    @Transaction
    @Query(
        "SELECT * FROM tasks " +
            "WHERE isCompleted = 0 AND dueDateMillis <= :maxDueDateMillis " +
            "ORDER BY dueDateMillis ASC, priority DESC"
    )
    fun observeUrgentPendingTasks(maxDueDateMillis: Long): Flow<List<TaskWithSubject>>

    @Query("SELECT * FROM tasks WHERE id = :taskId LIMIT 1")
    suspend fun getById(taskId: Long): Task?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(task: Task): Long

    @Update
    suspend fun update(task: Task)

    @Query("UPDATE tasks SET isCompleted = :isCompleted WHERE id = :taskId")
    suspend fun updateCompletion(taskId: Long, isCompleted: Boolean)

    @Delete
    suspend fun delete(task: Task)

    @Query("DELETE FROM tasks WHERE id = :taskId")
    suspend fun deleteById(taskId: Long)
}
