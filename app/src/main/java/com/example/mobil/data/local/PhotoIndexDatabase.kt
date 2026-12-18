package com.example.mobil.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [PhotoEmbeddingEntity::class],
    version = 1,
    exportSchema = false
)
abstract class PhotoIndexDatabase : RoomDatabase() {

    abstract fun photoEmbeddingDao(): PhotoEmbeddingDao

    companion object {
        private const val DATABASE_NAME = "turkish_photo_vector_index.db"

        @Volatile
        private var INSTANCE: PhotoIndexDatabase? = null

        fun getInstance(context: Context): PhotoIndexDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PhotoIndexDatabase::class.java,
                    DATABASE_NAME
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
