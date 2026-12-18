package com.example.mobil.ui.permissions

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

enum class GalleryAccessState {
    FULL_ACCESS,
    LIMITED_ACCESS,
    DENIED;

    val canReadGallery: Boolean
        get() = this == FULL_ACCESS || this == LIMITED_ACCESS
}

object GalleryPermissionHelper {

    fun requiredPermissions(): Array<String> {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES
            )
            else -> arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE
            )
        }
    }

    fun checkAccessState(context: Context): GalleryAccessState {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                hasPermission(context, Manifest.permission.READ_MEDIA_IMAGES) -> {
                GalleryAccessState.FULL_ACCESS
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                hasPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> {
                GalleryAccessState.LIMITED_ACCESS
            }
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU &&
                hasPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) -> {
                GalleryAccessState.FULL_ACCESS
            }
            else -> GalleryAccessState.DENIED
        }
    }

    private fun hasPermission(context: Context, permission: String): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            permission
        ) == PackageManager.PERMISSION_GRANTED
    }
}
