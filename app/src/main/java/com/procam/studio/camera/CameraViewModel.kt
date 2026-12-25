package com.procam.studio.camera

import android.app.Application
import android.net.Uri
import androidx.camera.view.PreviewView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val controller = CameraController(application.applicationContext)

    private val _uiState = MutableStateFlow(CameraUiState())
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    fun bindCamera(lifecycleOwner: LifecycleOwner, previewView: PreviewView) {
        controller.bindCamera(
            lifecycleOwner = lifecycleOwner,
            previewView = previewView,
            flashOption = _uiState.value.flashOption,
            onCapabilitiesDetected = { capabilities ->
                _uiState.update { it.copy(capabilities = capabilities) }
            },
            onZoomChanged = { ratio ->
                _uiState.update { it.copy(currentZoomRatio = ratio) }
            },
            onReady = {
                _uiState.update { it.copy(isCameraReady = true, errorMessage = null) }
            },
            onError = { error ->
                _uiState.update { it.copy(isCameraReady = false, errorMessage = error) }
            }
        )
    }

    fun cycleFlashMode() {
        if (!_uiState.value.capabilities.hasFlash) return
        val next = _uiState.value.flashOption.next()
        controller.setFlashMode(next)
        _uiState.update { it.copy(flashOption = next, statusMessage = "Flash: ${next.label}") }
    }

    fun setZoomRatio(ratio: Float) {
        if (!_uiState.value.capabilities.isZoomSupported) return
        controller.setZoomRatio(ratio)
    }

    fun applyPinchZoom(scaleFactor: Float) {
        if (!_uiState.value.capabilities.isZoomSupported) return
        val target = _uiState.value.currentZoomRatio * scaleFactor
        controller.setZoomRatio(target)
    }

    fun tapToFocus(previewView: PreviewView, x: Float, y: Float) {
        controller.tapToFocus(previewView, x, y)
    }

    fun capturePhoto() {
        if (_uiState.value.isCapturing || !_uiState.value.isCameraReady) return
        _uiState.update { it.copy(isCapturing = true, errorMessage = null) }

        controller.capturePhoto(
            onSaved = { uri: Uri ->
                _uiState.update {
                    it.copy(
                        isCapturing = false,
                        lastCapturedUri = uri,
                        statusMessage = "Photo saved to Gallery"
                    )
                }
            },
            onError = { error ->
                _uiState.update {
                    it.copy(
                        isCapturing = false,
                        errorMessage = error
                    )
                }
            }
        )
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    override fun onCleared() {
        super.onCleared()
        controller.release()
    }
}
