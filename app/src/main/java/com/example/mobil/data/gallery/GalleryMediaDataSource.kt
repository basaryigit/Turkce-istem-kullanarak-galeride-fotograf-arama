package com.example.mobil.data.gallery

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.core.graphics.scale
import androidx.core.net.toUri
import com.example.mobil.domain.model.GalleryPhoto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Cihaz galerisindeki fotoğrafları MediaStore üzerinden okuyan ve
 * görüntü kodlayıcı (Image Encoder) için güvenli ARGB_8888 Bitmap üreten veri kaynağı.
 */
class GalleryMediaDataSource(
    context: Context
) {
    private val contentResolver: ContentResolver = context.contentResolver

    suspend fun queryGalleryPhotos(): List<GalleryPhoto> = withContext(Dispatchers.IO) {
        val photos = mutableListOf<GalleryPhoto>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT
        )

        val sortOrder = "${MediaStore.Images.Media.DATE_MODIFIED} DESC"

        contentResolver.query(
            collection,
            projection,
            null,
            null,
            sortOrder
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val bucketColumn = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            val dateModifiedColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
            val widthColumn = cursor.getColumnIndex(MediaStore.Images.Media.WIDTH)
            val heightColumn = cursor.getColumnIndex(MediaStore.Images.Media.HEIGHT)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idColumn)
                val displayName = cursor.getString(nameColumn) ?: "IMG_$id"
                val bucketName = if (bucketColumn >= 0) {
                    cursor.getString(bucketColumn) ?: "Galeri"
                } else {
                    "Galeri"
                }
                val dateModified = cursor.getLong(dateModifiedColumn)
                val width = if (widthColumn >= 0) cursor.getInt(widthColumn) else 0
                val height = if (heightColumn >= 0) cursor.getInt(heightColumn) else 0
                val contentUri = ContentUris.withAppendedId(collection, id).toString()

                photos.add(
                    GalleryPhoto(
                        mediaStoreId = id,
                        contentUri = contentUri,
                        displayName = displayName,
                        bucketName = bucketName,
                        dateModifiedSeconds = dateModified,
                        width = width,
                        height = height
                    )
                )
            }
        }
        photos
    }

    /**
     * Model giriş boyutuna uygun (örn. 224x224) ölçeklenmiş ve piksel okunabilir
     * yazılım tabanlı ARGB_8888 Bitmap döndürür.
     */
    suspend fun loadScaledBitmap(
        contentUriString: String,
        targetSizePx: Int = 224
    ): Bitmap? = withContext(Dispatchers.IO) {
        val uri = contentUriString.toUri()
        try {
            val rawBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                contentResolver.loadThumbnail(uri, Size(targetSizePx * 2, targetSizePx * 2), null)
            } else {
                decodeSampledBitmapLegacy(uri, targetSizePx * 2)
            } ?: return@withContext null

            val softwareBitmap = if (rawBitmap.config != Bitmap.Config.ARGB_8888) {
                rawBitmap.copy(Bitmap.Config.ARGB_8888, false).also {
                    if (it !== rawBitmap) rawBitmap.recycle()
                }
            } else {
                rawBitmap
            }

            if (softwareBitmap.width == targetSizePx && softwareBitmap.height == targetSizePx) {
                softwareBitmap
            } else {
                CenterCropBitmapScaler.centerCropAndResize(softwareBitmap, targetSizePx).also {
                    if (it !== softwareBitmap) softwareBitmap.recycle()
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeSampledBitmapLegacy(uri: Uri, reqSize: Int): Bitmap? {
        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOptions)
        }
        if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) return null

        var inSampleSize = 1
        while (
            boundsOptions.outWidth / (inSampleSize * 2) >= reqSize &&
            boundsOptions.outHeight / (inSampleSize * 2) >= reqSize
        ) {
            inSampleSize *= 2
        }

        val decodeOptions = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        }
    }
}

internal object CenterCropBitmapScaler {
    fun centerCropAndResize(source: Bitmap, targetSize: Int): Bitmap {
        val minSide = minOf(source.width, source.height)
        val xOffset = (source.width - minSide) / 2
        val yOffset = (source.height - minSide) / 2
        val cropped = Bitmap.createBitmap(source, xOffset, yOffset, minSide, minSide)
        val scaled = cropped.scale(targetSize, targetSize)
        if (cropped !== source && cropped !== scaled) {
            cropped.recycle()
        }
        return scaled
    }
}
