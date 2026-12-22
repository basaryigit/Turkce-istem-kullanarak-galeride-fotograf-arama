package com.example.mobil.ui.search

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.mobil.PhotoSearchApp
import com.example.mobil.data.repository.PhotoSearchRepository
import com.example.mobil.domain.model.IndexProgress
import com.example.mobil.domain.model.PhotoSearchResult
import com.example.mobil.ui.permissions.GalleryAccessState
import com.example.mobil.worker.GalleryIndexWorker
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val minSimilarityThreshold: Float = 0.15f,
    val isSearching: Boolean = false,
    val lastSearchDurationMicros: Long? = null,
    val results: List<PhotoSearchResult> = emptyList(),
    val selectedResult: PhotoSearchResult? = null,
    val galleryAccessState: GalleryAccessState = GalleryAccessState.DENIED,
    val indexProgress: IndexProgress = IndexProgress(),
    val showFilterControls: Boolean = false,
    val suggestedPrompts: List<String> = DEFAULT_TURKISH_PROMPTS
) {
    companion object {
        val DEFAULT_TURKISH_PROMPTS = listOf(
            "çimende koşan köpek",
            "bisiklet süren kişi",
            "denizde dalgalarda sörf",
            "karda oynayan iki köpek",
            "futbol topuna vuran oyuncu",
            "parkta salıncakta çocuk",
            "sahilde deniz ve gün batımı"
        )
    }
}

@OptIn(FlowPreview::class)
class SearchViewModel(
    private val repository: PhotoSearchRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private val queryFlow = MutableStateFlow("")
    private val thresholdFlow = MutableStateFlow(0.15f)
    private var syncJob: Job? = null

    init {
        observeIndexProgress()
        observeSearchInputs()
    }

    private fun observeIndexProgress() {
        viewModelScope.launch {
            repository.indexProgress.collectLatest { progress ->
                val wasIndexing = _uiState.value.indexProgress.isIndexing
                _uiState.update { it.copy(indexProgress = progress) }
                if (wasIndexing && !progress.isIndexing) {
                    executeSearch(_uiState.value.query, _uiState.value.minSimilarityThreshold)
                }
            }
        }
    }

    private fun observeSearchInputs() {
        viewModelScope.launch {
            combine(
                queryFlow.debounce(180L).distinctUntilChanged(),
                thresholdFlow.debounce(120L).distinctUntilChanged()
            ) { query, threshold ->
                query to threshold
            }.collectLatest { (query, threshold) ->
                executeSearch(query, threshold)
            }
        }
    }

    fun onPermissionStateChanged(
        accessState: GalleryAccessState,
        appContext: Context
    ) {
        val previous = _uiState.value.galleryAccessState
        _uiState.update { it.copy(galleryAccessState = accessState) }

        if (accessState.canReadGallery && previous != accessState) {
            viewModelScope.launch {
                repository.refreshIndexSnapshot()
                executeSearch(_uiState.value.query, _uiState.value.minSimilarityThreshold)
                // İlk kurulumda veya yeni fotoğraflar eklendiğinde arka plan ön indekslemesini başlat
                GalleryIndexWorker.enqueueSync(appContext, forceFullReindex = false)
                triggerIncrementalSync()
            }
        }
    }

    fun onQueryChanged(newQuery: String) {
        _uiState.update { it.copy(query = newQuery) }
        queryFlow.value = newQuery
    }

    fun onSuggestionSelected(prompt: String) {
        onQueryChanged(prompt)
    }

    fun onClearQuery() {
        onQueryChanged("")
    }

    fun onThresholdChanged(newThreshold: Float) {
        val clamped = newThreshold.coerceIn(0f, 0.90f)
        _uiState.update { it.copy(minSimilarityThreshold = clamped) }
        thresholdFlow.value = clamped
    }

    fun onToggleFilterControls() {
        _uiState.update { it.copy(showFilterControls = !it.showFilterControls) }
    }

    fun onPhotoClicked(result: PhotoSearchResult) {
        _uiState.update { it.copy(selectedResult = result) }
    }

    fun onDismissPhotoDetail() {
        _uiState.update { it.copy(selectedResult = null) }
    }

    fun triggerIncrementalSync() {
        if (syncJob?.isActive == true) return
        syncJob = viewModelScope.launch {
            repository.syncGalleryIndex(forceFullReindex = false)
            executeSearch(_uiState.value.query, _uiState.value.minSimilarityThreshold)
        }
    }

    fun triggerFullReindex() {
        syncJob?.cancel()
        syncJob = viewModelScope.launch {
            repository.syncGalleryIndex(forceFullReindex = true)
            executeSearch(_uiState.value.query, _uiState.value.minSimilarityThreshold)
        }
    }

    private suspend fun executeSearch(query: String, threshold: Float) {
        _uiState.update { it.copy(isSearching = true) }
        val startNs = System.nanoTime()
        val matches = repository.searchByTurkishPrompt(
            turkishPrompt = query,
            minSimilarity = threshold
        )
        val elapsedMicros = (System.nanoTime() - startNs) / 1_000L
        _uiState.update {
            it.copy(
                isSearching = false,
                results = matches,
                lastSearchDurationMicros = if (query.isNotBlank()) elapsedMicros else null
            )
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as PhotoSearchApp
                SearchViewModel(repository = app.container.photoSearchRepository)
            }
        }
    }
}
