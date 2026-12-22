package com.example.mobil.ui.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import com.example.mobil.domain.model.GalleryPhoto
import com.example.mobil.domain.model.IndexProgress
import com.example.mobil.domain.model.ModelMode
import com.example.mobil.domain.model.PhotoSearchResult
import com.example.mobil.ui.permissions.GalleryAccessState
import com.example.mobil.ui.theme.MobilTheme
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    uiState: SearchUiState,
    onRequestPermissions: () -> Unit,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onSuggestionClick: (String) -> Unit,
    onThresholdChange: (Float) -> Unit,
    onToggleFilters: () -> Unit,
    onSyncIndexClick: () -> Unit,
    onFullReindexClick: () -> Unit,
    onPhotoClick: (PhotoSearchResult) -> Unit,
    onDismissPhotoDetail: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Türkçe Fotoğraf Arama",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Önceden İndeksli • Cihaz İçi Vektör Arama",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (uiState.galleryAccessState.canReadGallery) {
                        IconButton(
                            onClick = onToggleFilters
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "Benzerlik filtresi ayarları"
                            )
                        }
                        IconButton(
                            onClick = onSyncIndexClick,
                            enabled = !uiState.indexProgress.isIndexing
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Galeri indeksini güncelle"
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
        ) {
            if (!uiState.galleryAccessState.canReadGallery) {
                PermissionRequiredCard(
                    onRequestPermissions = onRequestPermissions,
                    modifier = Modifier.padding(top = 24.dp)
                )
            } else {
                if (uiState.galleryAccessState == GalleryAccessState.LIMITED_ACCESS) {
                    LimitedAccessBanner(
                        onManageSelection = onRequestPermissions
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                IndexStatusCard(
                    progress = uiState.indexProgress,
                    onSyncClick = onSyncIndexClick,
                    onFullReindexClick = onFullReindexClick
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = uiState.query,
                    onValueChange = onQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text("Türkçe istem yazın (ör. deniz ve mavi gökyüzü)")
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null
                        )
                    },
                    trailingIcon = {
                        if (uiState.query.isNotEmpty()) {
                            IconButton(onClick = onClearQuery) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = "Aramayı temizle"
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = { focusManager.clearFocus() }
                    )
                )

                Spacer(modifier = Modifier.height(8.dp))

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    items(uiState.suggestedPrompts) { prompt ->
                        SuggestionChip(
                            onClick = {
                                onSuggestionClick(prompt)
                                focusManager.clearFocus()
                            },
                            label = { Text(prompt) }
                        )
                    }
                }

                AnimatedVisibility(visible = uiState.showFilterControls) {
                    SimilarityThresholdCard(
                        threshold = uiState.minSimilarityThreshold,
                        onThresholdChange = onThresholdChange,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }

                SearchMetricsRow(
                    query = uiState.query,
                    resultCount = uiState.results.size,
                    searchDurationMicros = uiState.lastSearchDurationMicros,
                    modifier = Modifier.padding(vertical = 8.dp)
                )

                val noExactMatch = uiState.query.isNotBlank() &&
                    uiState.results.isNotEmpty() &&
                    uiState.results.none { it.similarityScore >= uiState.minSimilarityThreshold }
                val hasWeakResults = uiState.query.isNotBlank() &&
                    uiState.results.any { !it.isStrongMatch }
                if (noExactMatch) {
                    Text(
                        text = "Tam eşleşme bulunamadı, en yakın sonuçlar gösteriliyor.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                } else if (hasWeakResults) {
                    Text(
                        text = "Soluk gösterilen fotoğraflar daha zayıf eşleşmelerdir.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }

                if (uiState.results.isEmpty()) {
                    EmptyResultsPlaceholder(
                        isIndexing = uiState.indexProgress.isIndexing,
                        indexedCount = uiState.indexProgress.indexedCount,
                        hasQuery = uiState.query.isNotBlank(),
                        onSyncClick = onSyncIndexClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 112.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(
                            items = uiState.results,
                            key = { it.photo.mediaStoreId }
                        ) { item ->
                            PhotoResultGridCell(
                                item = item,
                                showSimilarityScore = uiState.query.isNotBlank(),
                                onClick = { onPhotoClick(item) }
                            )
                        }
                    }
                }
            }
        }
    }

    uiState.selectedResult?.let { selected ->
        PhotoDetailDialog(
            result = selected,
            showSimilarityScore = uiState.query.isNotBlank(),
            onDismiss = onDismissPhotoDetail
        )
    }
}

@Composable
private fun PermissionRequiredCard(
    onRequestPermissions: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.PhotoLibrary,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Galeri Erişim İzni Gerekli",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Fotoğraflarınız tamamen cihaz içinde analiz edilerek yerel bir vektör indeksi oluşturulur. Hiçbir fotoğraf buluta gönderilmez ve arama sırasında dinamik ML Kit çağrısı yapılmaz.",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(20.dp))
            Button(onClick = onRequestPermissions) {
                Text("Galeri İzni Ver")
            }
        }
    }
}

@Composable
private fun LimitedAccessBanner(
    onManageSelection: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Seçili fotoğraflara erişim açık",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            TextButton(onClick = onManageSelection) {
                Text("Fotoğraf Seçimini Yönet")
            }
        }
    }
}

@Composable
private fun IndexStatusCard(
    progress: IndexProgress,
    onSyncClick: () -> Unit,
    onFullReindexClick: () -> Unit
) {
    val isCustomOnnx = progress.modelMode == ModelMode.ONNX_CUSTOM_TURKISH
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Memory,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = if (isCustomOnnx) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = progress.modelMode.badgeTitle,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = "${progress.indexedCount} / ${progress.totalGalleryCount} indeksli",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (progress.isIndexing) {
                val fraction = if (progress.totalGalleryCount > 0) {
                    (progress.indexedCount.toFloat() / progress.totalGalleryCount.toFloat())
                        .coerceIn(0f, 1f)
                } else {
                    0f
                }
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Ön indeksleme sürüyor: ${progress.currentPhotoName ?: "..."}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = progress.errorMessage ?: progress.modelMode.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (progress.errorMessage != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    AssistChip(
                        onClick = if (progress.indexedCount == 0) onSyncClick else onFullReindexClick,
                        label = {
                            Text(
                                text = if (progress.indexedCount == 0) "İndeksle" else "Yeniden İndeksle",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SimilarityThresholdCard(
    threshold: Float,
    onThresholdChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Minimum Kosinüs Benzerliği Eşiği",
                    style = MaterialTheme.typography.labelMedium
                )
                Text(
                    text = "%${(threshold * 100).roundToInt()}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Slider(
                value = threshold,
                onValueChange = onThresholdChange,
                valueRange = 0f..0.75f
            )
        }
    }
}

@Composable
private fun SearchMetricsRow(
    query: String,
    resultCount: Int,
    searchDurationMicros: Long?,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (query.isBlank()) {
                "İndekslenmiş Galeri ($resultCount fotoğraf)"
            } else {
                "$resultCount eşleşen fotoğraf"
            },
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium
        )

        if (searchDurationMicros != null) {
            val formattedMs = String.format(Locale.US, "%.2f ms", searchDurationMicros / 1000.0)
            Text(
                text = "Vektör arama: $formattedMs",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun PhotoResultGridCell(
    item: PhotoSearchResult,
    showSimilarityScore: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .alpha(if (showSimilarityScore && !item.isStrongMatch) 0.4f else 1f)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = item.photo.contentUri,
            contentDescription = item.photo.displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        if (showSimilarityScore) {
            val percent = (item.similarityScore.coerceIn(0f, 1f) * 100).roundToInt()
            Surface(
                color = Color.Black.copy(alpha = 0.68f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
            ) {
                Text(
                    text = "%$percent",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))
                    )
                )
                .padding(horizontal = 6.dp, vertical = 4.dp)
        ) {
            Text(
                text = item.photo.bucketName,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun EmptyResultsPlaceholder(
    isIndexing: Boolean,
    indexedCount: Int,
    hasQuery: Boolean,
    onSyncClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.ImageSearch,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.outline
        )
        Spacer(modifier = Modifier.height(12.dp))
        val title = when {
            isIndexing -> "Fotoğraflarınız İndeksleniyor..."
            indexedCount == 0 -> "Henüz İndekslenmiş Fotoğraf Yok"
            hasQuery -> "Eşleşen Fotoğraf Bulunamadı"
            else -> "Galeri Boş Görünüyor"
        }
        val subtitle = when {
            isIndexing -> "Görüntü gömme vektörleri yerel veritabanına kaydediliyor."
            indexedCount == 0 -> "Galerideki fotoğraflardan Türkçe arama indeksi oluşturmak için indekslemeyi başlatın."
            hasQuery -> "Farklı bir Türkçe istem deneyebilir veya üstteki ayar ikonuyla benzerlik eşiğini düşürebilirsiniz."
            else -> "Cihaz galerisinde okunabilir fotoğraf bulunamadı."
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (!isIndexing && indexedCount == 0) {
            Spacer(modifier = Modifier.height(16.dp))
            FilledTonalButton(onClick = onSyncClick) {
                Text("Galeriyi Şimdi İndeksle")
            }
        }
    }
}

@Composable
private fun PhotoDetailDialog(
    result: PhotoSearchResult,
    showSimilarityScore: Boolean,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                AsyncImage(
                    model = result.photo.contentUri,
                    contentDescription = result.photo.displayName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = result.photo.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Klasör: ${result.photo.bucketName} • Çözünürlük: ${result.photo.width}x${result.photo.height}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (showSimilarityScore) {
                    val formatted = String.format(Locale.US, "%.4f", result.similarityScore)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Kosinüs Benzerlik Skoru: $formatted",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Kapat")
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SearchScreenPreview() {
    val samplePhotos = listOf(
        PhotoSearchResult(
            photo = GalleryPhoto(
                mediaStoreId = 1L,
                contentUri = "",
                displayName = "trabzon_sahil_gunbatimi.jpg",
                bucketName = "Kamera",
                dateModifiedSeconds = 1700000000L,
                width = 4000,
                height = 3000
            ),
            similarityScore = 0.87f,
            indexedAtMillis = 1700000100000L
        ),
        PhotoSearchResult(
            photo = GalleryPhoto(
                mediaStoreId = 2L,
                contentUri = "",
                displayName = "uzungol_doga.jpg",
                bucketName = "Gezi",
                dateModifiedSeconds = 1700000200L,
                width = 3840,
                height = 2160
            ),
            similarityScore = 0.74f,
            indexedAtMillis = 1700000300000L
        )
    )

    MobilTheme {
        SearchScreen(
            uiState = SearchUiState(
                query = "deniz ve gün batımı",
                galleryAccessState = GalleryAccessState.FULL_ACCESS,
                lastSearchDurationMicros = 1420L,
                results = samplePhotos,
                indexProgress = IndexProgress(
                    isIndexing = false,
                    totalGalleryCount = 248,
                    indexedCount = 248,
                    modelMode = ModelMode.ONNX_CUSTOM_TURKISH
                )
            ),
            onRequestPermissions = {},
            onQueryChange = {},
            onClearQuery = {},
            onSuggestionClick = {},
            onThresholdChange = {},
            onToggleFilters = {},
            onSyncIndexClick = {},
            onFullReindexClick = {},
            onPhotoClick = {},
            onDismissPhotoDetail = {}
        )
    }
}
