package com.example.mobil

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.mobil.ui.permissions.GalleryPermissionHelper
import com.example.mobil.ui.search.SearchScreen
import com.example.mobil.ui.search.SearchViewModel
import com.example.mobil.ui.theme.MobilTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MobilTheme {
                val viewModel: SearchViewModel = viewModel(factory = SearchViewModel.Factory)
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val context = LocalContext.current
                val lifecycleOwner = LocalLifecycleOwner.current

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) {
                    val updatedState = GalleryPermissionHelper.checkAccessState(context)
                    viewModel.onPermissionStateChanged(updatedState, context.applicationContext)
                }

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            val accessState = GalleryPermissionHelper.checkAccessState(context)
                            viewModel.onPermissionStateChanged(
                                accessState = accessState,
                                appContext = context.applicationContext
                            )
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                SearchScreen(
                    uiState = uiState,
                    onRequestPermissions = {
                        permissionLauncher.launch(GalleryPermissionHelper.requiredPermissions())
                    },
                    onQueryChange = viewModel::onQueryChanged,
                    onClearQuery = viewModel::onClearQuery,
                    onSuggestionClick = viewModel::onSuggestionSelected,
                    onThresholdChange = viewModel::onThresholdChanged,
                    onToggleFilters = viewModel::onToggleFilterControls,
                    onSyncIndexClick = viewModel::triggerIncrementalSync,
                    onFullReindexClick = viewModel::triggerFullReindex,
                    onPhotoClick = viewModel::onPhotoClicked,
                    onDismissPhotoDetail = viewModel::onDismissPhotoDetail
                )
            }
        }
    }
}
