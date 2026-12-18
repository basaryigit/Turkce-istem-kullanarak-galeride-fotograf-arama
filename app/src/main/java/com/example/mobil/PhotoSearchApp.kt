package com.example.mobil

import android.app.Application
import com.example.mobil.data.gallery.GalleryMediaDataSource
import com.example.mobil.data.local.PhotoIndexDatabase
import com.example.mobil.data.repository.PhotoSearchRepository
import com.example.mobil.ml.SemanticEmbeddingEngine
import com.example.mobil.ml.SemanticEmbeddingEngineFactory

class AppContainer(application: Application) {
    val database: PhotoIndexDatabase by lazy {
        PhotoIndexDatabase.getInstance(application)
    }

    val galleryMediaDataSource: GalleryMediaDataSource by lazy {
        GalleryMediaDataSource(application)
    }

    val embeddingEngine: SemanticEmbeddingEngine by lazy {
        SemanticEmbeddingEngineFactory.create(application)
    }

    val photoSearchRepository: PhotoSearchRepository by lazy {
        PhotoSearchRepository(
            dao = database.photoEmbeddingDao(),
            galleryDataSource = galleryMediaDataSource,
            embeddingEngine = embeddingEngine
        )
    }
}

class PhotoSearchApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
