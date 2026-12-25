package com.procam.studio.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.net.Uri
import android.util.Log
import android.util.Range
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.DynamicRange
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.procam.studio.settings.AppSettings
import com.procam.studio.settings.PhotoFormatOption
import com.procam.studio.util.MediaStoreUtils
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class CameraController(private val context: Context) {

    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private val cameraExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val rawCaptureHelper = RawCaptureHelper(context)

    private var cameraProvider: ProcessCameraProvider? = null
    private var extensionsManager: ExtensionsManager? = null
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var activeCameraId: String? = null

    @OptIn(ExperimentalCamera2Interop::class)
    fun bindCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        captureMode: CaptureMode,
        cameraLens: CameraLens,
        flashOption: FlashOption,
        torchEnabled: Boolean,
        hdrEnabled: Boolean,
        aspectRatio: AspectRatioOption,
        videoQuality: VideoQualityOption,
        videoFps: VideoFpsOption,
        stabilizationEnabled: Boolean,
        macroFocusFraction: Float,
        proSettings: ProManualSettings,
        appSettings: AppSettings,
        onCapabilitiesDetected: (CameraHardwareCapabilities) -> Unit,
        onZoomChanged: (Float) -> Unit,
        onReady: () -> Unit,
        onError: (String) -> Unit
    ) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                cameraProvider = provider

                val extFuture = ExtensionsManager.getInstanceAsync(context, provider)
                extFuture.addListener({
                    val extMgr = try {
                        extFuture.get()
                    } catch (_: Exception) {
                        null
                    }
                    extensionsManager = extMgr

                    bindWithProviderAndExtensions(
                        provider = provider,
                        extManager = extMgr,
                        lifecycleOwner = lifecycleOwner,
                        previewView = previewView,
                        captureMode = captureMode,
                        cameraLens = cameraLens,
                        flashOption = flashOption,
                        torchEnabled = torchEnabled,
                        hdrEnabled = hdrEnabled,
                        aspectRatio = aspectRatio,
                        videoQuality = videoQuality,
                        videoFps = videoFps,
                        stabilizationEnabled = stabilizationEnabled,
                        macroFocusFraction = macroFocusFraction,
                        proSettings = proSettings,
                        appSettings = appSettings,
                        onCapabilitiesDetected = onCapabilitiesDetected,
                        onZoomChanged = onZoomChanged,
                        onReady = onReady,
                        onError = onError
                    )
                }, mainExecutor)
            } catch (e: Exception) {
                Log.e(TAG, "Camera provider init failed", e)
                onError("Unable to initialize camera: ${e.localizedMessage ?: "Unknown error"}")
            }
        }, mainExecutor)
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun bindWithProviderAndExtensions(
        provider: ProcessCameraProvider,
        extManager: ExtensionsManager?,
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        captureMode: CaptureMode,
        cameraLens: CameraLens,
        flashOption: FlashOption,
        torchEnabled: Boolean,
        hdrEnabled: Boolean,
        aspectRatio: AspectRatioOption,
        videoQuality: VideoQualityOption,
        videoFps: VideoFpsOption,
        stabilizationEnabled: Boolean,
        macroFocusFraction: Float,
        proSettings: ProManualSettings,
        appSettings: AppSettings,
        onCapabilitiesDetected: (CameraHardwareCapabilities) -> Unit,
        onZoomChanged: (Float) -> Unit,
        onReady: () -> Unit,
        onError: (String) -> Unit
    ) {
        try {
            val hasBack = provider.hasCamera(CameraLens.BACK.selector)
            val hasFront = provider.hasCamera(CameraLens.FRONT.selector)
            val baseSelector = when {
                cameraLens == CameraLens.FRONT && hasFront -> CameraLens.FRONT.selector
                hasBack -> CameraLens.BACK.selector
                hasFront -> CameraLens.FRONT.selector
                else -> throw IllegalStateException("No camera hardware available on this device.")
            }

            val isHdrAvail = extManager?.isExtensionAvailable(baseSelector, ExtensionMode.HDR) == true
            val isNightAvail = extManager?.isExtensionAvailable(baseSelector, ExtensionMode.NIGHT) == true
            val isPortraitAvail = extManager?.isExtensionAvailable(baseSelector, ExtensionMode.BOKEH) == true

            var activeExtensionMode = ExtensionMode.NONE
            val effectiveSelector: CameraSelector = when {
                captureMode == CaptureMode.NIGHT && isNightAvail && extManager != null -> {
                    activeExtensionMode = ExtensionMode.NIGHT
                    extManager.getExtensionEnabledCameraSelector(baseSelector, ExtensionMode.NIGHT)
                }
                captureMode == CaptureMode.PORTRAIT && isPortraitAvail && extManager != null -> {
                    activeExtensionMode = ExtensionMode.BOKEH
                    extManager.getExtensionEnabledCameraSelector(baseSelector, ExtensionMode.BOKEH)
                }
                captureMode == CaptureMode.PHOTO && hdrEnabled && isHdrAvail && extManager != null -> {
                    activeExtensionMode = ExtensionMode.HDR
                    extManager.getExtensionEnabledCameraSelector(baseSelector, ExtensionMode.HDR)
                }
                else -> baseSelector
            }

            val ratioStrategy = when (aspectRatio) {
                AspectRatioOption.RATIO_16_9, AspectRatioOption.FULL ->
                    AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
                AspectRatioOption.RATIO_4_3, AspectRatioOption.RATIO_1_1 ->
                    AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
            }
            val resolutionSelector = ResolutionSelector.Builder()
                .setAspectRatioStrategy(ratioStrategy)
                .build()

            val preview = Preview.Builder()
                .apply {
                    if (activeExtensionMode == ExtensionMode.NONE) {
                        setResolutionSelector(resolutionSelector)
                    }
                }
                .build()
                .also { it.surfaceProvider = previewView.surfaceProvider }

            provider.unbindAll()

            val isVideoFamily = captureMode == CaptureMode.VIDEO || captureMode == CaptureMode.SLOW_MO
            val boundCamera: Camera

            if (!isVideoFamily) {
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .setJpegQuality(appSettings.imageQuality.qualityPercent)
                    .apply {
                        if (activeExtensionMode == ExtensionMode.NONE) {
                            setResolutionSelector(resolutionSelector)
                        }
                    }
                    .setFlashMode(flashOption.cameraXMode)
                    .build()
                imageCapture = capture
                videoCapture = null

                boundCamera = provider.bindToLifecycle(
                    lifecycleOwner,
                    effectiveSelector,
                    preview,
                    capture
                )
            } else {
                imageCapture = null
                val probeCamera = provider.bindToLifecycle(lifecycleOwner, baseSelector, preview)
                val videoCapabilities = Recorder.getVideoCapabilities(probeCamera.cameraInfo)
                val rawQualities = videoCapabilities.getSupportedQualities(DynamicRange.SDR)
                val supportedQualities = rawQualities.mapNotNull { VideoQualityOption.fromQuality(it) }

                val requestedQuality = if (captureMode == CaptureMode.SLOW_MO) {
                    if (VideoQualityOption.FHD in supportedQualities) VideoQualityOption.FHD
                    else supportedQualities.firstOrNull() ?: VideoQualityOption.HD
                } else {
                    if (videoQuality in supportedQualities) videoQuality
                    else supportedQualities.firstOrNull() ?: VideoQualityOption.HD
                }

                val fpsRanges = probeCamera.cameraInfo.supportedFrameRateRanges
                val highestFps = fpsRanges.maxOfOrNull { it.upper } ?: 30
                val targetFpsRange: Range<Int>? = if (captureMode == CaptureMode.SLOW_MO) {
                    fpsRanges.filter { it.upper >= 60 }.maxByOrNull { it.upper }
                        ?: fpsRanges.firstOrNull { it.upper == highestFps }
                } else if (videoFps == VideoFpsOption.FPS_60 && highestFps >= 60) {
                    fpsRanges.firstOrNull { it.lower == 60 && it.upper == 60 }
                        ?: fpsRanges.firstOrNull { it.upper >= 60 }
                } else {
                    fpsRanges.firstOrNull { it.lower == 30 && it.upper == 30 }
                }

                val qualitySelector = QualitySelector.from(
                    requestedQuality.quality,
                    FallbackStrategy.lowerQualityOrHigherThan(requestedQuality.quality)
                )
                val recorder = Recorder.Builder()
                    .setQualitySelector(qualitySelector)
                    .build()

                val videoBuilder = VideoCapture.Builder(recorder)
                if (videoCapabilities.isStabilizationSupported) {
                    videoBuilder.setVideoStabilizationEnabled(stabilizationEnabled)
                }
                if (targetFpsRange != null) {
                    videoBuilder.setTargetFrameRate(targetFpsRange)
                }

                val vCapture = videoBuilder.build()
                videoCapture = vCapture

                provider.unbindAll()
                boundCamera = provider.bindToLifecycle(
                    lifecycleOwner,
                    baseSelector,
                    preview,
                    vCapture
                )

                if (boundCamera.cameraInfo.hasFlashUnit()) {
                    boundCamera.cameraControl.enableTorch(torchEnabled)
                }
            }

            camera = boundCamera

            val camera2Info = Camera2CameraInfo.from(boundCamera.cameraInfo)
            activeCameraId = camera2Info.cameraId

            val isoRange = camera2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
            val exposureRange = camera2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
            val minFocusDist = camera2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
            val awbModes: List<WhiteBalanceMode> = camera2Info
                .getCameraCharacteristic(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES)
                ?.toList()
                ?.mapNotNull { WhiteBalanceMode.fromCamera2Value(it) }
                ?.distinct()
                ?.ifEmpty { listOf(WhiteBalanceMode.AUTO) }
                ?: listOf(WhiteBalanceMode.AUTO)

            val hwCaps = camera2Info.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
            val supportsRaw = hwCaps?.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW) == true

            val expState = boundCamera.cameraInfo.exposureState
            val proCaps = ProHardwareCapabilities(
                isExposureCompSupported = expState.isExposureCompensationSupported,
                minEvIndex = expState.exposureCompensationRange.lower,
                maxEvIndex = expState.exposureCompensationRange.upper,
                evStep = expState.exposureCompensationStep.toFloat(),
                isIsoSupported = isoRange != null && isoRange.upper > isoRange.lower,
                minIso = isoRange?.lower ?: 100,
                maxIso = isoRange?.upper ?: 100,
                isShutterSpeedSupported = exposureRange != null && exposureRange.upper > exposureRange.lower,
                minExposureTimeNs = exposureRange?.lower ?: 0L,
                maxExposureTimeNs = exposureRange?.upper ?: 0L,
                isManualFocusSupported = minFocusDist > 0f,
                minFocusDistance = minFocusDist,
                supportedWhiteBalances = awbModes,
                isRawSupported = supportsRaw
            )

            val zoomState = boundCamera.cameraInfo.zoomState.value
            val minZoom = zoomState?.minZoomRatio ?: 1f
            val maxZoom = zoomState?.maxZoomRatio ?: 1f

            val videoCaps = Recorder.getVideoCapabilities(boundCamera.cameraInfo)
            val detectedQualities = videoCaps.getSupportedQualities(DynamicRange.SDR)
                .mapNotNull { VideoQualityOption.fromQuality(it) }
                .ifEmpty { listOf(VideoQualityOption.HD) }

            val maxFps = boundCamera.cameraInfo.supportedFrameRateRanges.maxOfOrNull { it.upper } ?: 30
            val detectedFps = buildList {
                add(VideoFpsOption.FPS_30)
                if (maxFps >= 60) add(VideoFpsOption.FPS_60)
            }

            onCapabilitiesDetected(
                CameraHardwareCapabilities(
                    hasFlash = boundCamera.cameraInfo.hasFlashUnit(),
                    hasBackCamera = hasBack,
                    hasFrontCamera = hasFront,
                    minZoomRatio = minZoom,
                    maxZoomRatio = maxZoom,
                    isZoomSupported = maxZoom > minZoom,
                    supportedVideoQualities = detectedQualities,
                    supportedVideoFps = detectedFps,
                    maxSupportedFps = maxFps,
                    isVideoStabilizationSupported = videoCaps.isStabilizationSupported,
                    isHdrSupported = isHdrAvail,
                    isNightExtensionSupported = isNightAvail,
                    isPortraitSupported = isPortraitAvail,
                    isMacroSupported = minFocusDist >= 4.0f,
                    isSlowMotionSupported = maxFps >= 60,
                    proCapabilities = proCaps
                )
            )

            when (captureMode) {
                CaptureMode.PRO -> applyProSettings(proSettings)
                CaptureMode.MACRO -> {
                    if (minFocusDist > 0f) {
                        applyMacroFocus(minFocusDist * macroFocusFraction.coerceIn(0.4f, 1f))
                    }
                    if (boundCamera.cameraInfo.hasFlashUnit()) {
                        boundCamera.cameraControl.enableTorch(torchEnabled)
                    }
                }
                CaptureMode.NIGHT -> {
                    if (!isNightAvail && expState.isExposureCompensationSupported) {
                        val boost = (expState.exposureCompensationRange.upper / 3).coerceIn(0, 2)
                        boundCamera.cameraControl.setExposureCompensationIndex(boost)
                    }
                }
                else -> Unit
            }

            boundCamera.cameraInfo.zoomState.observe(lifecycleOwner) { state ->
                if (state != null) {
                    onZoomChanged(state.zoomRatio)
                }
            }

            onReady()
        } catch (e: Exception) {
            Log.e(TAG, "Camera binding failed", e)
            onError("Unable to start camera: ${e.localizedMessage ?: "Unknown error"}")
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    fun applyMacroFocus(focusDistanceDiopters: Float) {
        val boundCamera = camera ?: return
        try {
            val camera2Control = Camera2CameraControl.from(boundCamera.cameraControl)
            val options = CaptureRequestOptions.Builder()
                .setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF)
                .setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, focusDistanceDiopters)
                .build()
            camera2Control.setCaptureRequestOptions(options)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to apply macro focus", e)
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    fun applyProSettings(settings: ProManualSettings) {
        val boundCamera = camera ?: return
        try {
            if (boundCamera.cameraInfo.exposureState.isExposureCompensationSupported &&
                settings.manualIso == null &&
                settings.manualShutterNs == null
            ) {
                val range = boundCamera.cameraInfo.exposureState.exposureCompensationRange
                boundCamera.cameraControl.setExposureCompensationIndex(
                    settings.evIndex.coerceIn(range.lower, range.upper)
                )
            }

            val camera2Control = Camera2CameraControl.from(boundCamera.cameraControl)
            val optionsBuilder = CaptureRequestOptions.Builder()

            if (settings.manualIso != null || settings.manualShutterNs != null) {
                optionsBuilder.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AE_MODE,
                    CameraMetadata.CONTROL_AE_MODE_OFF
                )
                settings.manualIso?.let { iso ->
                    optionsBuilder.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso)
                }
                settings.manualShutterNs?.let { shutter ->
                    optionsBuilder.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, shutter)
                }
            } else {
                optionsBuilder.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AE_MODE,
                    CameraMetadata.CONTROL_AE_MODE_ON
                )
            }

            if (settings.manualFocusDistance != null) {
                optionsBuilder.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AF_MODE,
                    CameraMetadata.CONTROL_AF_MODE_OFF
                )
                optionsBuilder.setCaptureRequestOption(
                    CaptureRequest.LENS_FOCUS_DISTANCE,
                    settings.manualFocusDistance
                )
            } else {
                optionsBuilder.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AF_MODE,
                    CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                )
            }

            optionsBuilder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AWB_MODE,
                settings.whiteBalance.camera2Value
            )

            camera2Control.setCaptureRequestOptions(optionsBuilder.build())
        } catch (e: Exception) {
            Log.e(TAG, "Failed to apply Pro settings", e)
        }
    }

    fun setFlashMode(flashOption: FlashOption) {
        imageCapture?.flashMode = flashOption.cameraXMode
    }

    fun setTorchEnabled(enabled: Boolean) {
        val boundCamera = camera ?: return
        if (boundCamera.cameraInfo.hasFlashUnit()) {
            boundCamera.cameraControl.enableTorch(enabled)
        }
    }

    fun setZoomRatio(ratio: Float) {
        val boundCamera = camera ?: return
        val zoomState = boundCamera.cameraInfo.zoomState.value ?: return
        val clamped = ratio.coerceIn(zoomState.minZoomRatio, zoomState.maxZoomRatio)
        boundCamera.cameraControl.setZoomRatio(clamped)
    }

    fun tapToFocus(previewView: PreviewView, x: Float, y: Float) {
        val boundCamera = camera ?: return
        val factory = previewView.meteringPointFactory
        val point = factory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
        )
            .setAutoCancelDuration(3, TimeUnit.SECONDS)
            .build()
        boundCamera.cameraControl.startFocusAndMetering(action)
    }

    fun capturePhoto(
        appSettings: AppSettings,
        onSaved: (Uri) -> Unit,
        onError: (String) -> Unit
    ) {
        val capture = imageCapture
        if (capture == null) {
            onError("Camera is not ready for photo capture.")
            return
        }

        if (appSettings.photoFormat == PhotoFormatOption.JPEG) {
            val outputOptions = MediaStoreUtils.createPhotoOutputOptions(context, appSettings)
            capture.takePicture(
                outputOptions,
                cameraExecutor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        val savedUri = outputFileResults.savedUri
                        mainExecutor.execute {
                            if (savedUri != null) {
                                onSaved(savedUri)
                            } else {
                                onError("Photo saved, but URI could not be retrieved.")
                            }
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        Log.e(TAG, "Photo capture failed", exception)
                        mainExecutor.execute {
                            onError("Capture failed: ${exception.localizedMessage ?: "Unknown error"}")
                        }
                    }
                }
            )
        } else {
            val tempFile = File(context.cacheDir, "conv_${System.currentTimeMillis()}.jpg")
            val outputOptions = ImageCapture.OutputFileOptions.Builder(tempFile).build()
            capture.takePicture(
                outputOptions,
                cameraExecutor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        val convertedUri = MediaStoreUtils.saveConvertedPhotoToMediaStore(context, tempFile, appSettings)
                        mainExecutor.execute {
                            if (convertedUri != null) {
                                onSaved(convertedUri)
                            } else {
                                onError("Failed to save ${appSettings.photoFormat.label} image.")
                            }
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        if (tempFile.exists()) tempFile.delete()
                        mainExecutor.execute {
                            onError("Capture failed: ${exception.localizedMessage ?: "Unknown error"}")
                        }
                    }
                }
            )
        }
    }

    fun capturePhotoToFile(
        outputFile: File,
        onSaved: (File) -> Unit,
        onError: (String) -> Unit
    ) {
        val capture = imageCapture
        if (capture == null) {
            onError("Camera is not ready.")
            return
        }

        val outputOptions = ImageCapture.OutputFileOptions.Builder(outputFile).build()
        capture.takePicture(
            outputOptions,
            cameraExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    mainExecutor.execute { onSaved(outputFile) }
                }

                override fun onError(exception: ImageCaptureException) {
                    mainExecutor.execute {
                        onError("Frame capture failed: ${exception.localizedMessage ?: "Unknown error"}")
                    }
                }
            }
        )
    }

    fun captureRawDng(
        proSettings: ProManualSettings,
        onSaved: (Uri) -> Unit,
        onError: (String) -> Unit,
        onCompleteRebindNeeded: () -> Unit
    ) {
        val camId = activeCameraId
        if (camId == null) {
            onError("Active camera ID unavailable for RAW capture.")
            return
        }
        cameraProvider?.unbindAll()
        rawCaptureHelper.captureRawDng(
            cameraId = camId,
            proSettings = proSettings,
            onSaved = { uri -> mainExecutor.execute { onSaved(uri) } },
            onError = { err -> mainExecutor.execute { onError(err) } },
            onComplete = { mainExecutor.execute { onCompleteRebindNeeded() } }
        )
    }

    @SuppressLint("MissingPermission")
    fun startVideoRecording(
        appSettings: AppSettings,
        onStarted: (audioEnabled: Boolean) -> Unit,
        onDurationUpdate: (Long) -> Unit,
        onPaused: () -> Unit,
        onResumed: () -> Unit,
        onSaved: (Uri) -> Unit,
        onError: (String) -> Unit
    ) {
        val vCapture = videoCapture
        if (vCapture == null) {
            onError("Video camera is not ready yet.")
            return
        }

        val outputOptions = MediaStoreUtils.createVideoOutputOptions(context, appSettings)
        val hasAudioPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val pendingRecording = vCapture.output
            .prepareRecording(context, outputOptions)
            .apply {
                if (hasAudioPermission) {
                    withAudioEnabled()
                }
            }

        activeRecording = pendingRecording.start(mainExecutor) { event ->
            when (event) {
                is VideoRecordEvent.Start -> onStarted(hasAudioPermission)
                is VideoRecordEvent.Status -> {
                    val seconds = TimeUnit.NANOSECONDS.toSeconds(event.recordingStats.recordedDurationNanos)
                    onDurationUpdate(seconds)
                }
                is VideoRecordEvent.Pause -> onPaused()
                is VideoRecordEvent.Resume -> onResumed()
                is VideoRecordEvent.Finalize -> {
                    activeRecording = null
                    if (event.hasError()) {
                        Log.e(TAG, "Video recording error code: ${event.error}", event.cause)
                        onError("Video recording failed (code ${event.error}).")
                    } else {
                        val savedUri = event.outputResults.outputUri
                        if (savedUri != Uri.EMPTY) {
                            onSaved(savedUri)
                        } else {
                            onError("Video saved, but URI could not be retrieved.")
                        }
                    }
                }
            }
        }
    }

    fun pauseVideoRecording() {
        activeRecording?.pause()
    }

    fun resumeVideoRecording() {
        activeRecording?.resume()
    }

    fun stopVideoRecording() {
        activeRecording?.stop()
        activeRecording = null
    }

    fun release() {
        activeRecording?.stop()
        activeRecording = null
        cameraProvider?.unbindAll()
        cameraExecutor.shutdown()
    }

    companion object {
        private const val TAG = "CameraController"
    }
}
