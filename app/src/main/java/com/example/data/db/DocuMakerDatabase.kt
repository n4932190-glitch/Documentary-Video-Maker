package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ProjectEntity::class,
        ExportSessionEntity::class,
        ExportedVideoEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class DocuMakerDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun exportSessionDao(): ExportSessionDao
    abstract fun exportedVideoDao(): ExportedVideoDao

    companion object {
        @Volatile
        private var INSTANCE: DocuMakerDatabase? = null

        fun getInstance(context: Context): DocuMakerDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DocuMakerDatabase::class.java,
                    "documaker_studio.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
