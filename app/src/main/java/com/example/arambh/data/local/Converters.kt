package com.example.arambh.data.local

import androidx.room.TypeConverter
import com.example.arambh.data.local.entity.TaskPriority

class Converters {

    @TypeConverter
    fun fromTaskPriority(priority: TaskPriority): Int = priority.level

    @TypeConverter
    fun toTaskPriority(level: Int): TaskPriority = TaskPriority.fromLevel(level)
}
