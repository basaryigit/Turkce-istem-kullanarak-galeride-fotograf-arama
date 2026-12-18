package com.example.mobil.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.mobil.domain.model.GalleryPhoto

@Entity(
    tableName = "photo_embeddings",
    indices = [
        Index(value = ["date_modified_seconds"]),
        Index(value = ["model_version"])
    ]
)
data class PhotoEmbeddingEntity(
    @PrimaryKey
    @ColumnInfo(name = "media_store_id")
    val mediaStoreId: Long,

    @ColumnInfo(name = "content_uri")
    val contentUri: String,

    @ColumnInfo(name = "display_name")
    val displayName: String,

    @ColumnInfo(name = "bucket_name")
    val bucketName: String,

    @ColumnInfo(name = "date_modified_seconds")
    val dateModifiedSeconds: Long,

    @ColumnInfo(name = "width")
    val width: Int,

    @ColumnInfo(name = "height")
    val height: Int,

    @ColumnInfo(name = "embedding_dimension")
    val embeddingDimension: Int,

    @ColumnInfo(name = "embedding_blob", typeAffinity = ColumnInfo.BLOB)
    val embeddingBlob: ByteArray,

    @ColumnInfo(name = "model_version")
    val modelVersion: String,

    @ColumnInfo(name = "indexed_at_millis")
    val indexedAtMillis: Long
) {
    fun toGalleryPhoto(): GalleryPhoto = GalleryPhoto(
        mediaStoreId = mediaStoreId,
        contentUri = contentUri,
        displayName = displayName,
        bucketName = bucketName,
        dateModifiedSeconds = dateModifiedSeconds,
        width = width,
        height = height
    )

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PhotoEmbeddingEntity) return false
        return mediaStoreId == other.mediaStoreId &&
            dateModifiedSeconds == other.dateModifiedSeconds &&
            modelVersion == other.modelVersion &&
            embeddingBlob.contentEquals(other.embeddingBlob)
    }

    override fun hashCode(): Int {
        var result = mediaStoreId.hashCode()
        result = 31 * result + dateModifiedSeconds.hashCode()
        result = 31 * result + modelVersion.hashCode()
        result = 31 * result + embeddingBlob.contentHashCode()
        return result
    }
}

data class IndexedPhotoMeta(
    @ColumnInfo(name = "media_store_id")
    val mediaStoreId: Long,
    @ColumnInfo(name = "date_modified_seconds")
    val dateModifiedSeconds: Long,
    @ColumnInfo(name = "model_version")
    val modelVersion: String
)
