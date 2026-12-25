package com.procam.studio.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.procam.studio.camera.CameraViewModel
import com.procam.studio.gallery.GalleryViewModel
import com.procam.studio.permissions.CameraPermissionGate
import com.procam.studio.ui.camera.CameraScreen
import com.procam.studio.ui.editor.PhotoEditorScreen
import com.procam.studio.ui.gallery.GalleryScreen
import com.procam.studio.ui.gallery.MediaViewerScreen
import com.procam.studio.ui.settings.SettingsScreen

object Routes {
    const val CAMERA = "camera"
    const val GALLERY = "gallery"
    const val SETTINGS = "settings"
    const val VIEWER = "viewer/{uri}/{isVideo}"
    const val EDITOR = "editor/{uri}"

    fun viewer(uri: Uri, isVideo: Boolean): String =
        "viewer/${Uri.encode(uri.toString())}/$isVideo"

    fun editor(uri: Uri): String =
        "editor/${Uri.encode(uri.toString())}"
}

@Composable
fun AppNavigation() {
    val navController = rememberNavController()
    val cameraViewModel: CameraViewModel = viewModel()
    val galleryViewModel: GalleryViewModel = viewModel()

    NavHost(
        navController = navController,
        startDestination = Routes.CAMERA
    ) {
        composable(Routes.CAMERA) {
            CameraPermissionGate {
                CameraScreen(
                    viewModel = cameraViewModel,
                    onOpenGallery = {
                        navController.navigate(Routes.GALLERY)
                    },
                    onOpenSettings = {
                        navController.navigate(Routes.SETTINGS)
                    }
                )
            }
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.GALLERY) {
            GalleryScreen(
                viewModel = galleryViewModel,
                onBack = { navController.popBackStack() },
                onOpenMedia = { item ->
                    navController.navigate(Routes.viewer(item.uri, item.isVideo))
                }
            )
        }

        composable(
            route = Routes.VIEWER,
            arguments = listOf(
                navArgument("uri") { type = NavType.StringType },
                navArgument("isVideo") { type = NavType.BoolType }
            )
        ) { backStackEntry ->
            val encodedUri = backStackEntry.arguments?.getString("uri")
            val isVideo = backStackEntry.arguments?.getBoolean("isVideo") ?: false
            val mediaUri = encodedUri?.let { Uri.parse(Uri.decode(it)) }
            if (mediaUri != null) {
                MediaViewerScreen(
                    mediaUri = mediaUri,
                    isVideoFallback = isVideo,
                    galleryViewModel = galleryViewModel,
                    onBack = { navController.popBackStack() },
                    onEditPhoto = { uri ->
                        navController.navigate(Routes.editor(uri))
                    }
                )
            }
        }

        composable(
            route = Routes.EDITOR,
            arguments = listOf(
                navArgument("uri") { type = NavType.StringType }
            )
        ) { backStackEntry ->
            val encodedUri = backStackEntry.arguments?.getString("uri")
            val photoUri = encodedUri?.let { Uri.parse(Uri.decode(it)) }
            if (photoUri != null) {
                PhotoEditorScreen(
                    photoUri = photoUri,
                    onBack = { navController.popBackStack() },
                    onSaved = { savedUri ->
                        galleryViewModel.refresh()
                        navController.navigate(Routes.viewer(savedUri, false)) {
                            popUpTo(Routes.GALLERY)
                        }
                    }
                )
            }
        }
    }
}
