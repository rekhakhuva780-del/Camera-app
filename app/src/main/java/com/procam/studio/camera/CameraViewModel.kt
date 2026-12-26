package com.procam.studio.camera

import android.app.Application
import android.net.Uri
import androidx.camera.view.PreviewView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.procam.studio.settings.SettingsRepository
import com.procam.studio.util.ShutterSoundPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val settingsRepo = SettingsRepository.getInstance(appContext)
    private val controller = CameraController(appContext)
    private val soundPlayer = ShutterSoundPlayer()

    private val _uiState = MutableStateFlow(
        CameraUiState(
            cameraLens = settingsRepo.settings.value.defaultCamera,
            gridMode = settingsRepo.settings.value.gridMode
        )
    )
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private var timerJob: Job? = null
    private var timeLapseJob: Job? = null
    private val timeLapseFrames = mutableListOf<File>()
    private val panoramaFrames = mutableListOf<File>()

    private var lastLifecycleOwner: LifecycleOwner? = null
    private var lastPreviewView: PreviewView? = null

    init {
        viewModelScope.launch {
            settingsRepo.settings.collect { appSettings ->
                _uiState.update { it.copy(gridMode = appSettings.gridMode) }
            }
        }
    }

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
            hdrEnabled = current.isHdrEnabled,
            aspectRatio = current.aspectRatio,
            videoQuality = current.videoQuality,
            videoFps = current.videoFps,
            stabilizationEnabled = current.isStabilizationEnabled,
            macroFocusFraction = current.macroFocusFraction,
            proSettings = current.proSettings,
            appSettings = settingsRepo.settings.value,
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
                    val adjustedMode = if (state.captureMode in capabilities.availableModes) {
                        state.captureMode
                    } else {
                        CaptureMode.PHOTO
                    }
                    state.copy(
                        captureMode = adjustedMode,
                        capabilities = capabilities,
                        videoQuality = adjustedQuality,
                        videoFps = adjustedFps,
                        isHdrEnabled = if (capabilities.isHdrSupported) state.isHdrEnabled else false,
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
        val state = _uiState.value
        if (state.recordingState != RecordingState.IDLE ||
            state.isTimeLapseRunning ||
            state.isPanoramaCapturing ||
            state.isEncodingTimeLapse ||
            state.isStitchingPanorama
        ) return
        if (state.captureMode == mode) return

        timerJob?.cancel()
        val supportsTorchInMode = mode == CaptureMode.VIDEO || mode == CaptureMode.SLOW_MO || mode == CaptureMode.MACRO
        if (!supportsTorchInMode && state.isTorchEnabled) {
            controller.setTorchEnabled(false)
        }
        _uiState.update {
            it.copy(
                captureMode = mode,
                countdownSeconds = 0,
                isTorchEnabled = if (supportsTorchInMode) it.isTorchEnabled else false,
                isProPanelExpanded = if (mode == CaptureMode.PRO) true else it.isProPanelExpanded,
                errorMessage = null,
                statusMessage = when (mode) {
                    CaptureMode.FUNNY -> "Funny Photo: ${it.funnyEffect.label}"
                    CaptureMode.NIGHT -> if (it.capabilities.isNightExtensionSupported) "Night Mode (Hardware)" else "Night Mode (Low-Light)"
                    CaptureMode.PORTRAIT -> "Portrait Bokeh Mode"
                    CaptureMode.MACRO -> "Macro Close-Up Mode"
                    CaptureMode.SLOW_MO -> "Slow Motion (${it.capabilities.maxSupportedFps}fps)"
                    CaptureMode.TIME_LAPSE -> "Time Lapse (${it.timeLapseInterval.label})"
                    CaptureMode.PANORAMA -> "Panorama: Tap shutter & pan right"
                    else -> null
                }
            )
        }
    }

    fun selectFunnyEffect(effect: FunnyEffect) {
        _uiState.update {
            it.copy(funnyEffect = effect, statusMessage = "Funny Effect: ${effect.label}")
        }
    }

    fun setFunnyIntensity(intensity: Float) {
        _uiState.update { it.copy(funnyIntensity = intensity.coerceIn(0.25f, 1f)) }
    }

    fun setMemeText(topText: String, bottomText: String) {
        _uiState.update {
            it.copy(
                memeTopText = topText,
                memeBottomText = bottomText,
                statusMessage = "Meme text updated"
            )
        }
    }

    fun switchCamera() {
        val state = _uiState.value
        if (state.recordingState != RecordingState.IDLE || state.isTimeLapseRunning || state.isPanoramaCapturing) {
            _uiState.update { it.copy(statusMessage = "Stop active capture to switch camera") }
            return
        }
        val caps = state.capabilities
        if (!(caps.hasBackCamera && caps.hasFrontCamera)) return

        val nextLens = state.cameraLens.toggle()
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

    fun toggleHdr() {
        if (!_uiState.value.capabilities.isHdrSupported) return
        val next = !_uiState.value.isHdrEnabled
        _uiState.update {
            it.copy(isHdrEnabled = next, statusMessage = if (next) "HDR ON" else "HDR OFF")
        }
    }

    fun setMacroFocusFraction(fraction: Float) {
        val clamped = fraction.coerceIn(0.4f, 1f)
        _uiState.update { it.copy(macroFocusFraction = clamped) }
        val minDist = _uiState.value.capabilities.proCapabilities.minFocusDistance
        if (minDist > 0f) {
            controller.applyMacroFocus(minDist * clamped)
        }
    }

    fun cycleTimeLapseInterval() {
        if (_uiState.value.isTimeLapseRunning) return
        val next = _uiState.value.timeLapseInterval.next()
        _uiState.update {
            it.copy(timeLapseInterval = next, statusMessage = "Interval: ${next.label}")
        }
    }

    fun toggleTimeLapse() {
        if (_uiState.value.isEncodingTimeLapse) return
        if (_uiState.value.isTimeLapseRunning) {
            stopAndEncodeTimeLapse()
        } else {
            startTimeLapse()
        }
    }

    private fun startTimeLapse() {
        if (!_uiState.value.isCameraReady) return
        val cacheDir = File(appContext.cacheDir, "timelapse").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }
        timeLapseFrames.clear()
        soundPlayer.playVideoStart(settingsRepo.settings.value.shutterSoundEnabled)
        _uiState.update {
            it.copy(
                isTimeLapseRunning = true,
                timeLapseFramesCaptured = 0,
                errorMessage = null,
                statusMessage = "Time Lapse started (${it.timeLapseInterval.label})"
            )
        }

        timeLapseJob?.cancel()
        timeLapseJob = viewModelScope.launch {
            var index = 0
            while (isActive && _uiState.value.isTimeLapseRunning) {
                val frameFile = File(cacheDir, "tl_${index++}.jpg")
                var frameDone = false
                controller.capturePhotoToFile(
                    outputFile = frameFile,
                    onSaved = { saved ->
                        timeLapseFrames.add(saved)
                        _uiState.update { it.copy(timeLapseFramesCaptured = timeLapseFrames.size) }
                        frameDone = true
                    },
                    onError = { frameDone = true }
                )
                while (!frameDone && isActive) delay(50L)
                delay(_uiState.value.timeLapseInterval.intervalSec * 1000L)
            }
        }
    }

    private fun stopAndEncodeTimeLapse() {
        timeLapseJob?.cancel()
        soundPlayer.playVideoStop(settingsRepo.settings.value.shutterSoundEnabled)
        val captured = timeLapseFrames.toList()
        _uiState.update { it.copy(isTimeLapseRunning = false) }

        if (captured.size < 2) {
            cleanupTempFiles(captured)
            timeLapseFrames.clear()
            _uiState.update {
                it.copy(
                    timeLapseFramesCaptured = 0,
                    statusMessage = "Capture at least 2 frames for Time Lapse"
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isEncodingTimeLapse = true, statusMessage = "Encoding Time Lapse MP4...") }
            val savedUri = withContext(Dispatchers.IO) {
                val uri = TimeLapseEncoder.encodeFramesToMediaStore(appContext, captured, outputFps = 24)
                cleanupTempFiles(captured)
                uri
            }
            timeLapseFrames.clear()
            _uiState.update {
                it.copy(
                    isEncodingTimeLapse = false,
                    timeLapseFramesCaptured = 0,
                    lastCapturedMedia = if (savedUri != null) LastCapturedMedia(savedUri, isVideo = true) else it.lastCapturedMedia,
                    statusMessage = if (savedUri != null) "Time Lapse saved to Gallery" else null,
                    errorMessage = if (savedUri == null) "Failed to encode Time Lapse video" else null
                )
            }
        }
    }

    fun capturePanoramaFrame() {
        val state = _uiState.value
        if (!state.isCameraReady || state.isCapturing || state.isStitchingPanorama) return
        if (panoramaFrames.size >= 6) {
            finishPanorama()
            return
        }

        val cacheDir = File(appContext.cacheDir, "panorama").apply {
            if (!state.isPanoramaCapturing) {
                if (exists()) deleteRecursively()
                mkdirs()
                panoramaFrames.clear()
            } else if (!exists()) {
                mkdirs()
            }
        }

        val frameFile = File(cacheDir, "pano_${panoramaFrames.size}.jpg")
        soundPlayer.playShutter(settingsRepo.settings.value.shutterSoundEnabled)
        _uiState.update { it.copy(isCapturing = true, isPanoramaCapturing = true, errorMessage = null) }

        controller.capturePhotoToFile(
            outputFile = frameFile,
            onSaved = { saved ->
                panoramaFrames.add(saved)
                val count = panoramaFrames.size
                _uiState.update {
                    it.copy(
                        isCapturing = false,
                        panoramaFrameCount = count,
                        statusMessage = if (count >= 6) "Max 6 frames — stitching..." else "Frame $count/6 captured — pan right"
                    )
                }
                if (count >= 6) finishPanorama()
            },
            onError = { err ->
                _uiState.update { it.copy(isCapturing = false, errorMessage = err) }
            }
        )
    }

    fun finishPanorama() {
        if (_uiState.value.isStitchingPanorama) return
        val frames = panoramaFrames.toList()
        if (frames.size < 2) {
            cancelPanorama()
            _uiState.update { it.copy(statusMessage = "Capture at least 2 frames for Panorama") }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isPanoramaCapturing = false,
                    isStitchingPanorama = true,
                    statusMessage = "Stitching Panorama..."
                )
            }
            val savedUri = withContext(Dispatchers.IO) {
                val uri = PanoramaStitcher.stitchAndSave(appContext, frames)
                cleanupTempFiles(frames)
                uri
            }
            panoramaFrames.clear()
            _uiState.update {
                it.copy(
                    isStitchingPanorama = false,
                    panoramaFrameCount = 0,
                    lastCapturedMedia = if (savedUri != null) LastCapturedMedia(savedUri, isVideo = false) else it.lastCapturedMedia,
                    statusMessage = if (savedUri != null) "Panorama saved to Gallery" else null,
                    errorMessage = if (savedUri == null) "Panorama stitching failed" else null
                )
            }
        }
    }

    fun cancelPanorama() {
        cleanupTempFiles(panoramaFrames.toList())
        panoramaFrames.clear()
        _uiState.update {
            it.copy(
                isPanoramaCapturing = false,
                panoramaFrameCount = 0,
                statusMessage = "Panorama cancelled"
            )
        }
    }

    private fun cleanupTempFiles(files: List<File>) {
        files.forEach { file ->
            try { if (file.exists()) file.delete() } catch (_: Exception) {}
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
            it.copy(isTorchEnabled = next, statusMessage = if (next) "Torch ON" else "Torch OFF")
        }
    }

    fun cycleTimer() {
        val next = _uiState.value.timerOption.next()
        _uiState.update { it.copy(timerOption = next, statusMessage = "Timer: ${next.label}") }
    }

    fun cycleGridMode() {
        val next = _uiState.value.gridMode.next()
        settingsRepo.update { it.copy(gridMode = next) }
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
        val updated = _uiState.value.proSettings.copy(evIndex = evIndex, manualIso = null, manualShutterNs = null)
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
                statusMessage = if (next) "RAW/DNG Capture ON" else "Standard Format ON"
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
        val state = _uiState.value
        if (state.captureMode == CaptureMode.MACRO) return
        if (state.captureMode == CaptureMode.PRO && state.proSettings.manualFocusDistance != null) return
        controller.tapToFocus(previewView, x, y)
    }

    fun triggerStillCapture() {
        val state = _uiState.value
        if (state.isCapturing || state.isBurstCapturing || !state.isCameraReady) return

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
            state.captureMode == CaptureMode.FUNNY -> captureFunnyPhotoNow()
            state.captureMode == CaptureMode.PRO && state.proSettings.isRawEnabled -> captureRawNow()
            state.isBurstModeEnabled && state.captureMode == CaptureMode.PHOTO -> captureBurstNow()
            else -> captureSinglePhotoNow()
        }
    }

    private fun captureFunnyPhotoNow() {
        val state = _uiState.value
        val appSettings = settingsRepo.settings.value
        soundPlayer.playShutter(appSettings.shutterSoundEnabled)
        _uiState.update { it.copy(isCapturing = true, statusMessage = "Applying ${state.funnyEffect.label}...", errorMessage = null) }

        val tempFile = File(appContext.cacheDir, "funny_raw_${System.currentTimeMillis()}.jpg")
        controller.capturePhotoToFile(
            outputFile = tempFile,
            onSaved = { capturedFile ->
                viewModelScope.launch {
                    val savedUri = withContext(Dispatchers.IO) {
                        FunnyPhotoProcessor.applyFunnyEffectAndSave(
                            context = appContext,
                            tempPhotoFile = capturedFile,
                            effect = state.funnyEffect,
                            intensity = state.funnyIntensity,
                            isFrontCamera = state.cameraLens == CameraLens.FRONT,
                            appSettings = appSettings,
                            memeTopText = state.memeTopText,
                            memeBottomText = state.memeBottomText
                        )
                        
                    _uiState.update {
                        it.copy(
                            isCapturing = false,
                            lastCapturedMedia = if (savedUri != null) LastCapturedMedia(savedUri, isVideo = false) else it.lastCapturedMedia,
                            statusMessage = if (savedUri != null) "Funny Photo saved!" else null,
                            errorMessage = if (savedUri == null) "Failed to apply Funny effect" else null
                        )
                    }
                }
            },
            onError = { err ->
                _uiState.update { it.copy(isCapturing = false, errorMessage = err) }
            }
        )
    }

    private fun captureSinglePhotoNow() {
        val appSettings = settingsRepo.settings.value
        soundPlayer.playShutter(appSettings.shutterSoundEnabled)
        _uiState.update { it.copy(isCapturing = true, errorMessage = null) }
        controller.capturePhoto(
            appSettings = appSettings,
            onSaved = { uri: Uri ->
                _uiState.update {
                    it.copy(
                        isCapturing = false,
                        lastCapturedMedia = LastCapturedMedia(uri = uri, isVideo = false),
                        statusMessage = "Photo saved (${appSettings.photoFormat.extension.uppercase()})"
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
        val appSettings = settingsRepo.settings.value
        viewModelScope.launch {
            _uiState.update { it.copy(isBurstCapturing = true, errorMessage = null) }
            for (shot in 1..totalShots) {
                soundPlayer.playShutter(appSettings.shutterSoundEnabled)
                _uiState.update { it.copy(isCapturing = true, statusMessage = "Burst $shot / $totalShots") }
                var done = false
                controller.capturePhoto(
                    appSettings = appSettings,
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
                while (!done) delay(40L)
                delay(120L)
            }
            _uiState.update {
                it.copy(isBurstCapturing = false, statusMessage = "Burst complete ($totalShots photos)")
            }
        }
    }

    private fun captureRawNow() {
        soundPlayer.playShutter(settingsRepo.settings.value.shutterSoundEnabled)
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
        val appSettings = settingsRepo.settings.value
        soundPlayer.playVideoStart(appSettings.shutterSoundEnabled)
        controller.startVideoRecording(
            appSettings = appSettings,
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
                soundPlayer.playVideoStop(settingsRepo.settings.value.shutterSoundEnabled)
                _uiState.update {
                    it.copy(
                        recordingState = RecordingState.IDLE,
                        recordingDurationSec = 0L,
                        lastCapturedMedia = LastCapturedMedia(uri = uri, isVideo = true),
                        statusMessage = if (it.captureMode == CaptureMode.SLOW_MO) "Slow Motion saved to Gallery" else "Video saved to Gallery"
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
        timeLapseJob?.cancel()
        soundPlayer.release()
        controller.release()
    }
}
