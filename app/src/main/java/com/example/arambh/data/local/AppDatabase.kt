package com.example.arambh.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.arambh.data.local.dao.StudySessionDao
import com.example.arambh.data.local.dao.SubjectDao
import com.example.arambh.data.local.dao.TaskDao
import com.example.arambh.data.local.entity.StudySession
import com.example.arambh.data.local.entity.Subject
import com.example.arambh.data.local.entity.Task

@Database(
    entities = [
        Subject::class,
        Task::class,
        StudySession::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun subjectDao(): SubjectDao
    abstract fun taskDao(): TaskDao
    abstract fun studySessionDao(): StudySessionDao

    companion object {
        private const val DATABASE_NAME = "smart_arambh.db"

        private val DEFAULT_SUBJECTS = listOf(
            "Mathematics" to "#3B82F6",
            "Physics" to "#8B5CF6",
            "Computer Science" to "#FF6B1A",
            "Chemistry" to "#10B981",
            "English" to "#F59E0B"
        )

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(appContext: Context): AppDatabase {
            return Room.databaseBuilder(
                appContext,
                AppDatabase::class.java,
                DATABASE_NAME
            )
                .addCallback(SeedDatabaseCallback())
                .build()
        }

        private class SeedDatabaseCallback : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                seedDefaultSubjectsIfEmpty(db)
            }

            private fun seedDefaultSubjectsIfEmpty(db: SupportSQLiteDatabase) {
                val count = db.query("SELECT COUNT(*) FROM subjects").use { cursor ->
                    if (cursor.moveToFirst()) cursor.getInt(0) else 0
                }
                if (count > 0) return

                db.beginTransaction()
                try {
                    for ((name, colorCode) in DEFAULT_SUBJECTS) {
                        db.execSQL(
                            "INSERT INTO subjects (name, colorCode) VALUES (?, ?)",
                            arrayOf<Any>(name, colorCode)
                        )
                    }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
        }
    }
}
