package com.example.mobil.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface PhotoEmbeddingDao {

    @Query("SELECT COUNT(*) FROM photo_embeddings")
    fun observeIndexedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM photo_embeddings")
    suspend fun getIndexedCount(): Int

    @Query(
        "SELECT media_store_id, date_modified_seconds, model_version FROM photo_embeddings"
    )
    suspend fun getIndexedPhotoMetadata(): List<IndexedPhotoMeta>

    @Query("SELECT * FROM photo_embeddings ORDER BY date_modified_seconds DESC")
    suspend fun getAllEmbeddings(): List<PhotoEmbeddingEntity>

    @Upsert
    suspend fun upsert(entity: PhotoEmbeddingEntity)

    @Upsert
    suspend fun upsertAll(entities: List<PhotoEmbeddingEntity>)

    @Query("DELETE FROM photo_embeddings WHERE media_store_id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM photo_embeddings")
    suspend fun clearAll()
}
