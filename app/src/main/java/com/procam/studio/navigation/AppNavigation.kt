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
import com.procam.studio.scanner.ScannerViewModel
import com.procam.studio.ui.camera.CameraScreen
import com.procam.studio.ui.collage.CollageMakerScreen
import com.procam.studio.ui.editor.PhotoEditorScreen
import com.procam.studio.ui.gallery.GalleryScreen
import com.procam.studio.ui.gallery.MediaViewerScreen
import com.procam.studio.ui.scanner.DocumentEditorScreen
import com.procam.studio.ui.scanner.DocumentLibraryScreen
import com.procam.studio.ui.scanner.DocumentScannerCameraScreen
import com.procam.studio.ui.settings.SettingsScreen

object Routes {
    const val CAMERA = "camera"
    const val GALLERY = "gallery"
    const val COLLAGE = "collage"
    const val SETTINGS = "settings"
    const val VIEWER = "viewer/{uri}/{isVideo}"
    const val EDITOR = "editor/{uri}"
    const val SCANNER_CAMERA = "scanner_camera"
    const val DOC_EDITOR = "doc_editor"
    const val DOC_LIBRARY = "doc_library"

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
    val scannerViewModel: ScannerViewModel = viewModel()

    NavHost(
        navController = navController,
        startDestination = Routes.CAMERA
    ) {
        composable(Routes.CAMERA) {
            CameraPermissionGate {
                CameraScreen(
                    viewModel = cameraViewModel,
                    onOpenGallery = { navController.navigate(Routes.GALLERY) },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onOpenDocScanner = {
                        scannerViewModel.startNewDocumentSession()
                        navController.navigate(Routes.SCANNER_CAMERA)
                    }
                )
            }
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.GALLERY) {
            GalleryScreen(
                viewModel = galleryViewModel,
                onBack = { navController.popBackStack() },
                onOpenMedia = { item ->
                    navController.navigate(Routes.viewer(item.uri, item.isVideo))
                },
                onOpenCollage = {
                    navController.navigate(Routes.COLLAGE)
                }
            )
        }

        composable(Routes.COLLAGE) {
            CollageMakerScreen(
                onBack = { navController.popBackStack() },
                onSaved = { savedUri ->
                    galleryViewModel.refresh()
                    navController.navigate(Routes.viewer(savedUri, false)) {
                        popUpTo(Routes.GALLERY)
                    }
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
                    onEditPhoto = { uri -> navController.navigate(Routes.editor(uri)) }
                )
            }
        }

        composable(
            route = Routes.EDITOR,
            arguments = listOf(navArgument("uri") { type = NavType.StringType })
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

        composable(Routes.SCANNER_CAMERA) {
            CameraPermissionGate {
                DocumentScannerCameraScreen(
                    scannerViewModel = scannerViewModel,
                    onBack = { navController.popBackStack() },
                    onOpenEditor = { navController.navigate(Routes.DOC_EDITOR) },
                    onOpenLibrary = { navController.navigate(Routes.DOC_LIBRARY) }
                )
            }
        }

        composable(Routes.DOC_EDITOR) {
            DocumentEditorScreen(
                scannerViewModel = scannerViewModel,
                onBackToLibrary = {
                    navController.navigate(Routes.DOC_LIBRARY) {
                        popUpTo(Routes.CAMERA)
                    }
                },
                onAddPageViaCamera = {
                    navController.navigate(Routes.SCANNER_CAMERA)
                },
                onRetakePageViaCamera = { pageId ->
                    scannerViewModel.prepareRetakePage(pageId)
                    navController.navigate(Routes.SCANNER_CAMERA)
                }
            )
        }

        composable(Routes.DOC_LIBRARY) {
            DocumentLibraryScreen(
                scannerViewModel = scannerViewModel,
                onBack = {
                    navController.popBackStack(Routes.CAMERA, inclusive = false)
                },
                onNewScan = {
                    navController.navigate(Routes.SCANNER_CAMERA)
                },
                onOpenDocument = {
                    navController.navigate(Routes.DOC_EDITOR)
                },
                onAddPageToDocument = {
                    navController.navigate(Routes.SCANNER_CAMERA)
                }
            )
        }
    }
}
