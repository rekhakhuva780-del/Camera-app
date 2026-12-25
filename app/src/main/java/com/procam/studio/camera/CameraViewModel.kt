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
        val current = _uiState.value
        controller.bindCamera(
            lifecycleOwner = lifecycleOwner,
            previewView = previewView,
            captureMode = current.captureMode,
            cameraLens = current.cameraLens,
            flashOption = current.flashOption,
            torchEnabled = current.isTorchEnabled,
            videoQuality = current.videoQuality,
            videoFps = current.videoFps,
            stabilizationEnabled = current.isStabilizationEnabled,
            onCapabilitiesDetected = { capabilities ->
                _uiState.update { state ->
                    val adjustedQuality = if (state.videoQuality in capabilities.supportedVideoQualities) {
                        state.videoQuality
                    } else {
                        capabilities.supportedVideoQualities.firstOrNull() ?: VideoQualityOption.HD
                    }
                    val adjustedFps = if (state.videoFps in capabilities.supportedVideoFps) {
                        state.videoFps
                    } else {
                        VideoFpsOption.FPS_30
                    }
                    state.copy(
                        capabilities = capabilities,
                        videoQuality = adjustedQuality,
                        videoFps = adjustedFps,
                        isTorchEnabled = if (capabilities.hasFlash) state.isTorchEnabled else false,
                        isStabilizationEnabled = if (capabilities.isVideoStabilizationSupported) {
                            state.isStabilizationEnabled
                        } else {
                            false
                        }
                    )
                }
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

    fun selectCaptureMode(mode: CaptureMode) {
        if (_uiState.value.recordingState != RecordingState.IDLE) return
        if (_uiState.value.captureMode == mode) return
        if (mode == CaptureMode.PHOTO && _uiState.value.isTorchEnabled) {
            controller.setTorchEnabled(false)
        }
        _uiState.update {
            it.copy(
                captureMode = mode,
                isTorchEnabled = if (mode == CaptureMode.PHOTO) false else it.isTorchEnabled,
                errorMessage = null
            )
        }
    }

    fun switchCamera() {
        if (_uiState.value.recordingState != RecordingState.IDLE) {
            _uiState.update { it.copy(statusMessage = "Stop recording to switch camera") }
            return
        }
        val caps = _uiState.value.capabilities
        if (!(caps.hasBackCamera && caps.hasFrontCamera)) return

        val nextLens = _uiState.value.cameraLens.toggle()
        _uiState.update {
            it.copy(
                cameraLens = nextLens,
                isTorchEnabled = false,
                currentZoomRatio = 1f,
                statusMessage = if (nextLens == CameraLens.FRONT) "Front Camera" else "Back Camera"
            )
        }
    }

    fun cycleFlashMode() {
        if (!_uiState.value.capabilities.hasFlash) return
        val next = _uiState.value.flashOption.next()
        controller.setFlashMode(next)
        _uiState.update { it.copy(flashOption = next, statusMessage = "Flash: ${next.label}") }
    }

    fun toggleTorch() {
        if (!_uiState.value.capabilities.hasFlash) return
        val next = !_uiState.value.isTorchEnabled
        controller.setTorchEnabled(next)
        _uiState.update {
            it.copy(
                isTorchEnabled = next,
                statusMessage = if (next) "Torch ON" else "Torch OFF"
            )
        }
    }

    fun cycleVideoQuality() {
        if (_uiState.value.recordingState != RecordingState.IDLE) return
        val supported = _uiState.value.capabilities.supportedVideoQualities
        if (supported.size <= 1) return
        val currentIdx = supported.indexOf(_uiState.value.videoQuality).coerceAtLeast(0)
        val next = supported[(currentIdx + 1) % supported.size]
        _uiState.update {
            it.copy(videoQuality = next, statusMessage = "Video Quality: ${next.label}")
        }
    }

    fun cycleVideoFps() {
        if (_uiState.value.recordingState != RecordingState.IDLE) return
        val supported = _uiState.value.capabilities.supportedVideoFps
        if (supported.size <= 1) return
        val currentIdx = supported.indexOf(_uiState.value.videoFps).coerceAtLeast(0)
        val next = supported[(currentIdx + 1) % supported.size]
        _uiState.update {
            it.copy(videoFps = next, statusMessage = "Frame Rate: ${next.label}")
        }
    }

    fun toggleStabilization() {
        if (_uiState.value.recordingState != RecordingState.IDLE) return
        if (!_uiState.value.capabilities.isVideoStabilizationSupported) return
        val next = !_uiState.value.isStabilizationEnabled
        _uiState.update {
            it.copy(
                isStabilizationEnabled = next,
                statusMessage = if (next) "Stabilization ON" else "Stabilization OFF"
            )
        }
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
                        lastCapturedMedia = LastCapturedMedia(uri = uri, isVideo = false),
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

    fun toggleVideoRecording() {
        when (_uiState.value.recordingState) {
            RecordingState.IDLE -> startVideoRecording()
            RecordingState.RECORDING, RecordingState.PAUSED -> stopVideoRecording()
        }
    }

    private fun startVideoRecording() {
        if (!_uiState.value.isCameraReady) return
        controller.startVideoRecording(
            onStarted = { audioEnabled ->
                _uiState.update {
                    it.copy(
                        recordingState = RecordingState.RECORDING,
                        recordingDurationSec = 0L,
                        errorMessage = null,
                        statusMessage = if (audioEnabled) null else "Recording without audio"
                    )
                }
            },
            onDurationUpdate = { seconds ->
                _uiState.update { it.copy(recordingDurationSec = seconds) }
            },
            onPaused = {
                _uiState.update {
                    it.copy(
                        recordingState = RecordingState.PAUSED,
                        statusMessage = "Recording Paused"
                    )
                }
            },
            onResumed = {
                _uiState.update {
                    it.copy(
                        recordingState = RecordingState.RECORDING,
                        statusMessage = "Recording Resumed"
                    )
                }
            },
            onSaved = { uri ->
                _uiState.update {
                    it.copy(
                        recordingState = RecordingState.IDLE,
                        recordingDurationSec = 0L,
                        lastCapturedMedia = LastCapturedMedia(uri = uri, isVideo = true),
                        statusMessage = "Video saved to Gallery"
                    )
                }
            },
            onError = { error ->
                _uiState.update {
                    it.copy(
                        recordingState = RecordingState.IDLE,
                        recordingDurationSec = 0L,
                        errorMessage = error
                    )
                }
            }
        )
    }

    fun togglePauseResumeRecording() {
        when (_uiState.value.recordingState) {
            RecordingState.RECORDING -> controller.pauseVideoRecording()
            RecordingState.PAUSED -> controller.resumeVideoRecording()
            RecordingState.IDLE -> Unit
        }
    }

    fun stopVideoRecording() {
        controller.stopVideoRecording()
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    override fun onCleared() {
        super.onCleared()
        controller.release()
    }
}
