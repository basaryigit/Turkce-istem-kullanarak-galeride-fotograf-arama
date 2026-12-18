package com.example.mobil.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.mobil.PhotoSearchApp

/**
 * Uygulama arka plandayken bile galeri fotoğraflarının gömme (embedding) indeksini
 * güvenli biçimde güncelleyen WorkManager işçisi.
 */
class GalleryIndexWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? PhotoSearchApp ?: return Result.failure()
        val forceFull = inputData.getBoolean(KEY_FORCE_FULL_REINDEX, false)

        return app.container.photoSearchRepository
            .syncGalleryIndex(forceFullReindex = forceFull)
            .fold(
                onSuccess = { indexedCount ->
                    Result.success(workDataOf(KEY_NEWLY_INDEXED_COUNT to indexedCount))
                },
                onFailure = {
                    Result.retry()
                }
            )
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "turkish_gallery_preindex_work"
        const val KEY_FORCE_FULL_REINDEX = "force_full_reindex"
        const val KEY_NEWLY_INDEXED_COUNT = "newly_indexed_count"

        fun enqueueSync(context: Context, forceFullReindex: Boolean = false) {
            val request = OneTimeWorkRequestBuilder<GalleryIndexWorker>()
                .setInputData(workDataOf(KEY_FORCE_FULL_REINDEX to forceFullReindex))
                .build()

            val policy = if (forceFullReindex) {
                ExistingWorkPolicy.REPLACE
            } else {
                ExistingWorkPolicy.KEEP
            }

            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(UNIQUE_WORK_NAME, policy, request)
        }
    }
}
