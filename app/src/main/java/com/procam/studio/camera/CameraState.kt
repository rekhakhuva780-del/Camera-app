package com.procam.studio.camera

import android.net.Uri
import androidx.camera.core.ImageCapture

enum class FlashOption(val cameraXMode: Int, val label: String) {
    AUTO(ImageCapture.FLASH_MODE_AUTO, "AUTO"),
    ON(ImageCapture.FLASH_MODE_ON, "ON"),
    OFF(ImageCapture.FLASH_MODE_OFF, "OFF");

    fun next(): FlashOption = when (this) {
        AUTO -> ON
        ON -> OFF
        OFF -> AUTO
    }
}

data class CameraHardwareCapabilities(
    val hasFlash: Boolean = false,
    val minZoomRatio: Float = 1f,
    val maxZoomRatio: Float = 1f,
    val isZoomSupported: Boolean = false
)

data class CameraUiState(
    val isCameraReady: Boolean = false,
    val isCapturing: Boolean = false,
    val flashOption: FlashOption = FlashOption.AUTO,
    val currentZoomRatio: Float = 1f,
    val capabilities: CameraHardwareCapabilities = CameraHardwareCapabilities(),
    val lastCapturedUri: Uri? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)
