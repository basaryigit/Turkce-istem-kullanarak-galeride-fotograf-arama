package com.example.mobil.data.repository

import com.example.mobil.data.gallery.GalleryMediaDataSource
import com.example.mobil.data.local.EmbeddingSerializer
import com.example.mobil.data.local.PhotoEmbeddingDao
import com.example.mobil.data.local.PhotoEmbeddingEntity
import com.example.mobil.domain.model.GalleryPhoto
import com.example.mobil.domain.model.IndexProgress
import com.example.mobil.domain.model.PhotoSearchResult
import com.example.mobil.ml.EmbeddingMath
import com.example.mobil.ml.SemanticEmbeddingEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Ön indeksleme (pre-indexing) ve Türkçe istem tabanlı vektör aramasını yöneten ana Repository.
 *
 * Şartname Özgünlük Kriterleri (Bölüm 2.1):
 * (a) Galeri fotoğrafları önceden analiz edilerek yerel Room veritabanında vektör indeksi oluşturulur.
 * (b) Arama anında fotoğraflar tekrar işlenmez ve ML Kit gibi araçlara dinamik ihtiyaç duyulmaz;
 *     yalnızca Türkçe istemin vektörü üretilip önceden çıkarılmış fotoğraf vektörleriyle karşılaştırılır.
 */
class PhotoSearchRepository(
    private val dao: PhotoEmbeddingDao,
    private val galleryDataSource: GalleryMediaDataSource,
    private val embeddingEngine: SemanticEmbeddingEngine
) {
    private class CachedPhotoVector(
        val photo: GalleryPhoto,
        val vector: FloatArray,
        val indexedAtMillis: Long
    )

    private val syncMutex = Mutex()
    private val cacheMutex = Mutex()
    private var memoryCache: List<CachedPhotoVector>? = null

    private val _indexProgress = MutableStateFlow(
        IndexProgress(modelMode = embeddingEngine.modelMode)
    )
    val indexProgress: StateFlow<IndexProgress> = _indexProgress.asStateFlow()

    fun observeIndexedCount(): Flow<Int> = dao.observeIndexedCount()

    suspend fun refreshIndexSnapshot() = withContext(Dispatchers.IO) {
        val indexedCount = dao.getIndexedCount()
        val galleryCount = runCatching { galleryDataSource.queryGalleryPhotos().size }
            .getOrDefault(indexedCount)
        _indexProgress.update { current ->
            current.copy(
                totalGalleryCount = galleryCount,
                indexedCount = indexedCount,
                modelMode = embeddingEngine.modelMode
            )
        }
    }

    /**
     * Galerideki yeni veya değişmiş fotoğrafları tespit edip yalnızca farkı indeksler,
     * silinmiş fotoğrafları indeksten temizler.
     */
    suspend fun syncGalleryIndex(forceFullReindex: Boolean = false): Result<Int> =
        withContext(Dispatchers.IO) {
            if (syncMutex.isLocked) {
                return@withContext Result.success(0)
            }
            syncMutex.withLock {
                runCatching {
                    if (forceFullReindex) {
                        dao.clearAll()
                        invalidateCache()
                    }

                    val currentModelVersion = embeddingEngine.modelMode.versionTag
                    val galleryPhotos = galleryDataSource.queryGalleryPhotos()
                    val existingMetaById = dao.getIndexedPhotoMetadata()
                        .associateBy { it.mediaStoreId }

                    val galleryIds = galleryPhotos.asSequence().map { it.mediaStoreId }.toHashSet()
                    val deletedIds = existingMetaById.keys.filter { it !in galleryIds }
                    if (deletedIds.isNotEmpty()) {
                        deletedIds.chunked(500).forEach { chunk ->
                            dao.deleteByIds(chunk)
                        }
                        invalidateCache()
                    }

                    val pendingPhotos = galleryPhotos.filter { photo ->
                        val meta = existingMetaById[photo.mediaStoreId]
                        meta == null ||
                            meta.dateModifiedSeconds != photo.dateModifiedSeconds ||
                            meta.modelVersion != currentModelVersion
                    }

                    val alreadyValidCount = galleryPhotos.size - pendingPhotos.size
                    _indexProgress.update {
                        it.copy(
                            isIndexing = true,
                            totalGalleryCount = galleryPhotos.size,
                            indexedCount = alreadyValidCount,
                            newlyIndexedInRun = 0,
                            targetToIndexInRun = pendingPhotos.size,
                            currentPhotoName = pendingPhotos.firstOrNull()?.displayName,
                            modelMode = embeddingEngine.modelMode,
                            errorMessage = null
                        )
                    }

                    var newlyIndexed = 0
                    val batchBuffer = ArrayList<PhotoEmbeddingEntity>(BATCH_UPSERT_SIZE)

                    for (photo in pendingPhotos) {
                        _indexProgress.update { state ->
                            state.copy(currentPhotoName = photo.displayName)
                        }

                        val bitmap = galleryDataSource.loadScaledBitmap(
                            contentUriString = photo.contentUri,
                            targetSizePx = embeddingEngine.imageInputSizePx
                        ) ?: continue

                        val vector = try {
                            embeddingEngine.encodeImage(bitmap)
                        } finally {
                            if (!bitmap.isRecycled) {
                                bitmap.recycle()
                            }
                        }

                        val entity = PhotoEmbeddingEntity(
                            mediaStoreId = photo.mediaStoreId,
                            contentUri = photo.contentUri,
                            displayName = photo.displayName,
                            bucketName = photo.bucketName,
                            dateModifiedSeconds = photo.dateModifiedSeconds,
                            width = photo.width,
                            height = photo.height,
                            embeddingDimension = vector.size,
                            embeddingBlob = EmbeddingSerializer.toByteArray(vector),
                            modelVersion = currentModelVersion,
                            indexedAtMillis = System.currentTimeMillis()
                        )
                        batchBuffer.add(entity)
                        newlyIndexed += 1

                        if (batchBuffer.size >= BATCH_UPSERT_SIZE) {
                            dao.upsertAll(batchBuffer)
                            batchBuffer.clear()
                            invalidateCache()
                        }

                        _indexProgress.update { state ->
                            state.copy(
                                indexedCount = alreadyValidCount + newlyIndexed,
                                newlyIndexedInRun = newlyIndexed
                            )
                        }
                    }

                    if (batchBuffer.isNotEmpty()) {
                        dao.upsertAll(batchBuffer)
                        batchBuffer.clear()
                        invalidateCache()
                    }

                    val finalCount = dao.getIndexedCount()
                    _indexProgress.update { state ->
                        state.copy(
                            isIndexing = false,
                            totalGalleryCount = galleryPhotos.size,
                            indexedCount = finalCount,
                            newlyIndexedInRun = newlyIndexed,
                            currentPhotoName = null,
                            lastSyncTimestampMillis = System.currentTimeMillis(),
                            errorMessage = null
                        )
                    }
                    newlyIndexed
                }.onFailure { throwable ->
                    _indexProgress.update { state ->
                        state.copy(
                            isIndexing = false,
                            currentPhotoName = null,
                            errorMessage = throwable.localizedMessage ?: "İndeksleme sırasında hata oluştu."
                        )
                    }
                }
            }
        }

    /**
     * Önceden oluşturulmuş vektör indeksinde Türkçe doğal dil istemiyle arama yapar.
     * Arama anında hiçbir fotoğraf dosyası açılmaz veya görüntü modeli çalıştırılmaz.
     */
    suspend fun searchByTurkishPrompt(
        turkishPrompt: String,
        minSimilarity: Float = 0.05f,
        maxResults: Int = 120
    ): List<PhotoSearchResult> = withContext(Dispatchers.Default) {
        val cachedVectors = getOrLoadCachedVectors()
        if (cachedVectors.isEmpty()) return@withContext emptyList()

        val trimmed = turkishPrompt.trim()
        if (trimmed.isEmpty()) {
            return@withContext cachedVectors
                .take(maxResults)
                .map { item ->
                    PhotoSearchResult(
                        photo = item.photo,
                        similarityScore = 1f,
                        indexedAtMillis = item.indexedAtMillis
                    )
                }
        }

        val queryVector = embeddingEngine.encodeTurkishText(trimmed)
        val expectedDim = queryVector.size

        val ranked = cachedVectors
            .asSequence()
            .filter { it.vector.size == expectedDim }
            .map { item ->
                val score = EmbeddingMath.cosineSimilarityNormalized(queryVector, item.vector)
                PhotoSearchResult(
                    photo = item.photo,
                    similarityScore = score,
                    indexedAtMillis = item.indexedAtMillis
                )
            }
            .sortedByDescending { it.similarityScore }
            .toList()

        // Eşiği geçen sonuçlar gösterilir; hiçbiri geçmezse bile en iyi tahminler boş ekran yerine listelenir.
        val aboveThreshold = ranked.filter { it.similarityScore >= minSimilarity }
        val finalList = if (aboveThreshold.size >= MIN_RESULTS_ALWAYS_SHOWN) {
            aboveThreshold
        } else {
            ranked.take(MIN_RESULTS_ALWAYS_SHOWN)
        }
        // Eşiği geçenler ve en yüksek puana çok yakın (olası) olanlar normal, diğerleri soluk gösterilir.
        val topScore = ranked.firstOrNull()?.similarityScore ?: return@withContext emptyList()
        finalList.take(maxResults).map {
            it.copy(
                isStrongMatch = it.similarityScore >= minSimilarity ||
                    it.similarityScore >= topScore - NEAR_TOP_MARGIN
            )
        }
    }

    suspend fun clearIndex() = withContext(Dispatchers.IO) {
        dao.clearAll()
        invalidateCache()
        _indexProgress.update {
            it.copy(
                indexedCount = 0,
                newlyIndexedInRun = 0,
                targetToIndexInRun = 0,
                lastSyncTimestampMillis = null
            )
        }
    }

    private suspend fun getOrLoadCachedVectors(): List<CachedPhotoVector> =
        cacheMutex.withLock {
            memoryCache?.let { return@withLock it }
            val loaded = withContext(Dispatchers.IO) {
                val activeVersion = embeddingEngine.modelMode.versionTag
                dao.getAllEmbeddings()
                    .filter { it.modelVersion == activeVersion }
                    .map { entity ->
                        CachedPhotoVector(
                            photo = entity.toGalleryPhoto(),
                            vector = EmbeddingSerializer.toFloatArray(entity.embeddingBlob),
                            indexedAtMillis = entity.indexedAtMillis
                        )
                    }
            }
            memoryCache = loaded
            loaded
        }

    private suspend fun invalidateCache() {
        cacheMutex.withLock {
            memoryCache = null
        }
    }

    companion object {
        private const val BATCH_UPSERT_SIZE = 16
        private const val MIN_RESULTS_ALWAYS_SHOWN = 12
        private const val NEAR_TOP_MARGIN = 0.03f
    }
}
