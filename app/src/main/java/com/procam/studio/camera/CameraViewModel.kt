package com.procam.studio.camera

import android.app.Application
import android.net.Uri
import androidx.camera.view.PreviewView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val controller = CameraController(application.applicationContext)

    private val _uiState = MutableStateFlow(CameraUiState())
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private var timerJob: Job? = null
    private var lastLifecycleOwner: LifecycleOwner? = null
    private var lastPreviewView: PreviewView? = null

    fun bindCamera(lifecycleOwner: LifecycleOwner, previewView: PreviewView) {
        lastLifecycleOwner = lifecycleOwner
        lastPreviewView = previewView
        val current = _uiState.value
        controller.bindCamera(
            lifecycleOwner = lifecycleOwner,
            previewView = previewView,
            captureMode = current.captureMode,
            cameraLens = current.cameraLens,
            flashOption = current.flashOption,
            torchEnabled = current.isTorchEnabled,
            aspectRatio = current.aspectRatio,
            videoQuality = current.videoQuality,
            videoFps = current.videoFps,
            stabilizationEnabled = current.isStabilizationEnabled,
            proSettings = current.proSettings,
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
                        },
                        proSettings = state.proSettings.copy(
                            isRawEnabled = if (capabilities.proCapabilities.isRawSupported) {
                                state.proSettings.isRawEnabled
                            } else {
                                false
                            }
                        )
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
        timerJob?.cancel()
        if (mode != CaptureMode.VIDEO && _uiState.value.isTorchEnabled) {
            controller.setTorchEnabled(false)
        }
        _uiState.update {
            it.copy(
                captureMode = mode,
                countdownSeconds = 0,
                isTorchEnabled = if (mode != CaptureMode.VIDEO) false else it.isTorchEnabled,
                isProPanelExpanded = if (mode == CaptureMode.PRO) true else it.isProPanelExpanded,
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
                proSettings = ProManualSettings(),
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

    fun cycleTimer() {
        val next = _uiState.value.timerOption.next()
        _uiState.update { it.copy(timerOption = next, statusMessage = "Timer: ${next.label}") }
    }

    fun cycleGridMode() {
        val next = _uiState.value.gridMode.next()
        _uiState.update { it.copy(gridMode = next, statusMessage = "Grid: ${next.label}") }
    }

    fun toggleLevelIndicator() {
        val next = !_uiState.value.isLevelEnabled
        _uiState.update {
            it.copy(
                isLevelEnabled = next,
                statusMessage = if (next) "Level Indicator ON" else "Level Indicator OFF"
            )
        }
    }

    fun cycleAspectRatio() {
        if (_uiState.value.recordingState != RecordingState.IDLE) return
        val next = _uiState.value.aspectRatio.next()
        _uiState.update { it.copy(aspectRatio = next, statusMessage = "Aspect Ratio: ${next.label}") }
    }

    fun toggleBurstMode() {
        val next = !_uiState.value.isBurstModeEnabled
        _uiState.update {
            it.copy(
                isBurstModeEnabled = next,
                statusMessage = if (next) "Burst Mode ON (5 shots)" else "Burst Mode OFF"
            )
        }
    }

    fun toggleProPanel() {
        _uiState.update { it.copy(isProPanelExpanded = !it.isProPanelExpanded) }
    }

    fun selectProTab(tab: ProControlTab) {
        _uiState.update { it.copy(selectedProTab = tab) }
    }

    fun setEvIndex(evIndex: Int) {
        val updated = _uiState.value.proSettings.copy(
            evIndex = evIndex,
            manualIso = null,
            manualShutterNs = null
        )
        _uiState.update { it.copy(proSettings = updated) }
        controller.applyProSettings(updated)
    }

    fun setManualIso(iso: Int?) {
        val updated = _uiState.value.proSettings.copy(manualIso = iso)
        _uiState.update { it.copy(proSettings = updated) }
        controller.applyProSettings(updated)
    }

    fun setManualShutter(shutterNs: Long?) {
        val updated = _uiState.value.proSettings.copy(manualShutterNs = shutterNs)
        _uiState.update { it.copy(proSettings = updated) }
        controller.applyProSettings(updated)
    }

    fun setManualFocus(focusDistance: Float?) {
        val updated = _uiState.value.proSettings.copy(manualFocusDistance = focusDistance)
        _uiState.update { it.copy(proSettings = updated) }
        controller.applyProSettings(updated)
    }

    fun setWhiteBalance(mode: WhiteBalanceMode) {
        val updated = _uiState.value.proSettings.copy(whiteBalance = mode)
        _uiState.update { it.copy(proSettings = updated, statusMessage = "WB: ${mode.label}") }
        controller.applyProSettings(updated)
    }

    fun toggleRawCapture() {
        if (!_uiState.value.capabilities.proCapabilities.isRawSupported) return
        val next = !_uiState.value.proSettings.isRawEnabled
        _uiState.update {
            it.copy(
                proSettings = it.proSettings.copy(isRawEnabled = next),
                statusMessage = if (next) "RAW/DNG Capture ON" else "JPEG Capture ON"
            )
        }
    }

    fun resetProSettings() {
        val reset = ProManualSettings()
        _uiState.update { it.copy(proSettings = reset, statusMessage = "Pro Controls Reset to AUTO") }
        controller.applyProSettings(reset)
    }

    fun cycleVideoQuality() {
        if (_uiState.value.recordingState != RecordingState.IDLE) return
        val supported = _uiState.value.capabilities.supportedVideoQualities
        if (supported.size <= 1) return
        val currentIdx = supported.indexOf(_uiState.value.videoQuality).coerceAtLeast(0)
        val next = supported[(currentIdx + 1) % supported.size]
        _uiState.update { it.copy(videoQuality = next, statusMessage = "Video Quality: ${next.label}") }
    }

    fun cycleVideoFps() {
        if (_uiState.value.recordingState != RecordingState.IDLE) return
        val supported = _uiState.value.capabilities.supportedVideoFps
        if (supported.size <= 1) return
        val currentIdx = supported.indexOf(_uiState.value.videoFps).coerceAtLeast(0)
        val next = supported[(currentIdx + 1) % supported.size]
        _uiState.update { it.copy(videoFps = next, statusMessage = "Frame Rate: ${next.label}") }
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
        if (_uiState.value.captureMode == CaptureMode.PRO &&
            _uiState.value.proSettings.manualFocusDistance != null
        ) {
            return
        }
        controller.tapToFocus(previewView, x, y)
    }

    fun triggerStillCapture() {
        val state = _uiState.value
        if (state.isCapturing || state.isBurstCapturing || !state.isCameraReady) return

        // Cancel active countdown if shutter tapped again
        if (state.countdownSeconds > 0) {
            timerJob?.cancel()
            _uiState.update { it.copy(countdownSeconds = 0, statusMessage = "Timer Cancelled") }
            return
        }

        val delaySeconds = state.timerOption.seconds
        if (delaySeconds > 0) {
            timerJob?.cancel()
            timerJob = viewModelScope.launch {
                for (sec in delaySeconds downTo 1) {
                    _uiState.update { it.copy(countdownSeconds = sec) }
                    delay(1000L)
                }
                _uiState.update { it.copy(countdownSeconds = 0) }
                executeCaptureNow()
            }
        } else {
            executeCaptureNow()
        }
    }

    private fun executeCaptureNow() {
        val state = _uiState.value
        when {
            state.captureMode == CaptureMode.PRO && state.proSettings.isRawEnabled -> captureRawNow()
            state.isBurstModeEnabled -> captureBurstNow()
            else -> captureSinglePhotoNow()
        }
    }

    private fun captureSinglePhotoNow() {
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
                _uiState.update { it.copy(isCapturing = false, errorMessage = error) }
            }
        )
    }

    private fun captureBurstNow() {
        val totalShots = 5
        viewModelScope.launch {
            _uiState.update { it.copy(isBurstCapturing = true, errorMessage = null) }
            for (shot in 1..totalShots) {
                _uiState.update { it.copy(isCapturing = true, statusMessage = "Burst $shot / $totalShots") }
                var done = false
                controller.capturePhoto(
                    onSaved = { uri ->
                        _uiState.update {
                            it.copy(
                                isCapturing = false,
                                lastCapturedMedia = LastCapturedMedia(uri = uri, isVideo = false)
                            )
                        }
                        done = true
                    },
                    onError = { err ->
                        _uiState.update { it.copy(isCapturing = false, errorMessage = err) }
                        done = true
                    }
                )
                while (!done) {
                    delay(40L)
                }
                delay(120L)
            }
            _uiState.update {
                it.copy(isBurstCapturing = false, statusMessage = "Burst complete ($totalShots photos)")
            }
        }
    }

    private fun captureRawNow() {
        _uiState.update { it.copy(isCapturing = true, statusMessage = "Capturing RAW/DNG...", errorMessage = null) }
        controller.captureRawDng(
            proSettings = _uiState.value.proSettings,
            onSaved = { uri ->
                _uiState.update {
                    it.copy(
                        isCapturing = false,
                        lastCapturedMedia = LastCapturedMedia(uri = uri, isVideo = false),
                        statusMessage = "RAW (.dng) saved to Gallery"
                    )
                }
            },
            onError = { err ->
                _uiState.update { it.copy(isCapturing = false, errorMessage = err) }
            },
            onCompleteRebindNeeded = {
                val owner = lastLifecycleOwner
                val preview = lastPreviewView
                if (owner != null && preview != null) {
                    bindCamera(owner, preview)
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
                _uiState.update { it.copy(recordingState = RecordingState.PAUSED, statusMessage = "Recording Paused") }
            },
            onResumed = {
                _uiState.update { it.copy(recordingState = RecordingState.RECORDING, statusMessage = "Recording Resumed") }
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
        timerJob?.cancel()
        controller.release()
    }
}
