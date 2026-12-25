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
import com.procam.studio.ui.preview.QuickPreviewScreen

object Routes {
    const val CAMERA = "camera"
    const val PREVIEW = "preview/{uri}"

    fun preview(uri: Uri): String = "preview/${Uri.encode(uri.toString())}"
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
                    onOpenQuickPreview = { uri ->
                        navController.navigate(Routes.preview(uri))
                    }
                )
            }
        }

        composable(
            route = Routes.PREVIEW,
            arguments = listOf(navArgument("uri") { type = NavType.StringType })
        ) { backStackEntry ->
            val encodedUri = backStackEntry.arguments?.getString("uri")
            val photoUri = encodedUri?.let { Uri.parse(Uri.decode(it)) }
            if (photoUri != null) {
                QuickPreviewScreen(
                    photoUri = photoUri,
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}
