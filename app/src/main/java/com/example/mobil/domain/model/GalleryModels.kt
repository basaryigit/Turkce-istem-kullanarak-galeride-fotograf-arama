package com.example.mobil.domain.model

data class GalleryPhoto(
    val mediaStoreId: Long,
    val contentUri: String,
    val displayName: String,
    val bucketName: String,
    val dateModifiedSeconds: Long,
    val width: Int,
    val height: Int
)

data class PhotoSearchResult(
    val photo: GalleryPhoto,
    val similarityScore: Float,
    val indexedAtMillis: Long,
    /** false ise sonuç eşiğin altında ve en iyi sonuçtan uzaktır; arayüzde soluk gösterilir. */
    val isStrongMatch: Boolean = true
)

enum class ModelMode(
    val badgeTitle: String,
    val description: String,
    val versionTag: String
) {
    ONNX_CUSTOM_TURKISH(
        badgeTitle = "Eğitilmiş Türkçe ONNX Modeli Aktif",
        description = "Cihaz içi görüntü ve Türkçe metin ONNX kodlayıcıları (assets/models) kullanılıyor.",
        // Model dosyaları (image/text encoder) her değiştiğinde bu etiketi artırın: eski indeks otomatik yeniden üretilir.
        versionTag = "onnx-tr-v3"
    ),
    FALLBACK_VISUAL_PROTOTYPE(
        badgeTitle = "Prototip Vektör Motoru (ONNX Bekleniyor)",
        description = "assets/models/ altında henüz .onnx modeli bulunamadı; mimari doğrulama için yerel renk/doku semantik prototip kodlayıcı çalışıyor.",
        versionTag = "prototype-v1"
    )
}

data class IndexProgress(
    val isIndexing: Boolean = false,
    val totalGalleryCount: Int = 0,
    val indexedCount: Int = 0,
    val newlyIndexedInRun: Int = 0,
    val targetToIndexInRun: Int = 0,
    val currentPhotoName: String? = null,
    val lastSyncTimestampMillis: Long? = null,
    val modelMode: ModelMode = ModelMode.FALLBACK_VISUAL_PROTOTYPE,
    val errorMessage: String? = null
)
