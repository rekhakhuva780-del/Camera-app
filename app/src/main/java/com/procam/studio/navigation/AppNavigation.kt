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
import com.procam.studio.permissions.CameraPermissionGate
import com.procam.studio.ui.camera.CameraScreen
import com.procam.studio.ui.editor.PhotoEditorScreen
import com.procam.studio.ui.preview.QuickPreviewScreen

object Routes {
    const val CAMERA = "camera"
    const val PREVIEW = "preview/{uri}/{isVideo}"
    const val EDITOR = "editor/{uri}"

    fun preview(uri: Uri, isVideo: Boolean): String =
        "preview/${Uri.encode(uri.toString())}/$isVideo"

    fun editor(uri: Uri): String =
        "editor/${Uri.encode(uri.toString())}"
}

@Composable
fun AppNavigation() {
    val navController = rememberNavController()
    val cameraViewModel: CameraViewModel = viewModel()

    NavHost(
        navController = navController,
        startDestination = Routes.CAMERA
    ) {
        composable(Routes.CAMERA) {
            CameraPermissionGate {
                CameraScreen(
                    viewModel = cameraViewModel,
                    onOpenQuickPreview = { uri, isVideo ->
                        navController.navigate(Routes.preview(uri, isVideo))
                    }
                )
            }
        }

        composable(
            route = Routes.PREVIEW,
            arguments = listOf(
                navArgument("uri") { type = NavType.StringType },
                navArgument("isVideo") { type = NavType.BoolType }
            )
        ) { backStackEntry ->
            val encodedUri = backStackEntry.arguments?.getString("uri")
            val isVideo = backStackEntry.arguments?.getBoolean("isVideo") ?: false
            val mediaUri = encodedUri?.let { Uri.parse(Uri.decode(it)) }
            if (mediaUri != null) {
                QuickPreviewScreen(
                    mediaUri = mediaUri,
                    isVideo = isVideo,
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
                        navController.navigate(Routes.preview(savedUri, false)) {
                            popUpTo(Routes.CAMERA)
                        }
                    }
                )
            }
        }
    }
}
