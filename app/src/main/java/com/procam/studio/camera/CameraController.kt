package com.procam.studio.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import android.util.Range
import androidx.camera.core.Camera
import androidx.camera.core.DynamicRange
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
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
import com.procam.studio.util.MediaStoreUtils
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class CameraController(private val context: Context) {

    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private val cameraExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null

    fun bindCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        captureMode: CaptureMode,
        cameraLens: CameraLens,
        flashOption: FlashOption,
        torchEnabled: Boolean,
        videoQuality: VideoQualityOption,
        videoFps: VideoFpsOption,
        stabilizationEnabled: Boolean,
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

                val hasBack = provider.hasCamera(CameraLens.BACK.selector)
                val hasFront = provider.hasCamera(CameraLens.FRONT.selector)
                val targetSelector = when {
                    cameraLens == CameraLens.FRONT && hasFront -> CameraLens.FRONT.selector
                    hasBack -> CameraLens.BACK.selector
                    hasFront -> CameraLens.FRONT.selector
                    else -> throw IllegalStateException("No camera hardware available on this device.")
                }

                val preview = Preview.Builder()
                    .build()
                    .also { it.surfaceProvider = previewView.surfaceProvider }

                provider.unbindAll()

                val boundCamera: Camera
                if (captureMode == CaptureMode.PHOTO) {
                    val capture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                        .setFlashMode(flashOption.cameraXMode)
                        .build()
                    imageCapture = capture
                    videoCapture = null

                    boundCamera = provider.bindToLifecycle(
                        lifecycleOwner,
                        targetSelector,
                        preview,
                        capture
                    )
                } else {
                    imageCapture = null

                    // Inspect supported FPS and video capabilities via a quick Preview bind first
                    val probeCamera = provider.bindToLifecycle(lifecycleOwner, targetSelector, preview)
                    val videoCapabilities = Recorder.getVideoCapabilities(probeCamera.cameraInfo)
                    val rawQualities = videoCapabilities.getSupportedQualities(DynamicRange.SDR)
                    val supportedQualities = rawQualities.mapNotNull { VideoQualityOption.fromQuality(it) }
                    val effectiveQuality = if (videoQuality in supportedQualities) {
                        videoQuality
                    } else {
                        supportedQualities.firstOrNull() ?: VideoQualityOption.HD
                    }

                    val fpsRanges = probeCamera.cameraInfo.supportedFrameRateRanges
                    val supports60Fps = fpsRanges.any { it.upper >= 60 }
                    val targetFpsRange: Range<Int>? = if (videoFps == VideoFpsOption.FPS_60 && supports60Fps) {
                        fpsRanges.firstOrNull { it.lower == 60 && it.upper == 60 }
                            ?: fpsRanges.firstOrNull { it.upper >= 60 }
                    } else {
                        fpsRanges.firstOrNull { it.lower == 30 && it.upper == 30 }
                    }

                    val qualitySelector = QualitySelector.from(
                        effectiveQuality.quality,
                        FallbackStrategy.lowerQualityOrHigherThan(effectiveQuality.quality)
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
                        targetSelector,
                        preview,
                        vCapture
                    )

                    if (boundCamera.cameraInfo.hasFlashUnit()) {
                        boundCamera.cameraControl.enableTorch(torchEnabled)
                    }
                }

                camera = boundCamera

                val zoomState = boundCamera.cameraInfo.zoomState.value
                val minZoom = zoomState?.minZoomRatio ?: 1f
                val maxZoom = zoomState?.maxZoomRatio ?: 1f

                val videoCaps = Recorder.getVideoCapabilities(boundCamera.cameraInfo)
                val detectedQualities = videoCaps.getSupportedQualities(DynamicRange.SDR)
                    .mapNotNull { VideoQualityOption.fromQuality(it) }
                    .ifEmpty { listOf(VideoQualityOption.HD) }

                val detectedFps = buildList {
                    add(VideoFpsOption.FPS_30)
                    if (boundCamera.cameraInfo.supportedFrameRateRanges.any { it.upper >= 60 }) {
                        add(VideoFpsOption.FPS_60)
                    }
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
                        isVideoStabilizationSupported = videoCaps.isStabilizationSupported
                    )
                )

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
        }, mainExecutor)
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
        onSaved: (Uri) -> Unit,
        onError: (String) -> Unit
    ) {
        val capture = imageCapture
        if (capture == null) {
            onError("Camera is not ready for photo capture.")
            return
        }

        val outputOptions = MediaStoreUtils.createPhotoOutputOptions(context)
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
    }

    @SuppressLint("MissingPermission")
    fun startVideoRecording(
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

        val outputOptions = MediaStoreUtils.createVideoOutputOptions(context)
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
                is VideoRecordEvent.Start -> {
                    onStarted(hasAudioPermission)
                }
                is VideoRecordEvent.Status -> {
                    val seconds = TimeUnit.NANOSECONDS.toSeconds(event.recordingStats.recordedDurationNanos)
                    onDurationUpdate(seconds)
                }
                is VideoRecordEvent.Pause -> {
                    onPaused()
                }
                is VideoRecordEvent.Resume -> {
                    onResumed()
                }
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
