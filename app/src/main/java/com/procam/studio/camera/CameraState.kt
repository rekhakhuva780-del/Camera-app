package com.procam.studio.camera

import android.net.Uri
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.video.Quality

enum class CaptureMode(val label: String) {
    PHOTO("PHOTO"),
    VIDEO("VIDEO"),
    FUNNY("FUNNY"),
    PRO("PRO"),
    NIGHT("NIGHT"),
    PORTRAIT("PORTRAIT"),
    MACRO("MACRO"),
    SLOW_MO("SLOW-MO"),
    TIME_LAPSE("TIMELAPSE"),
    PANORAMA("PANO")
}

enum class TimeLapseInterval(val intervalSec: Int, val label: String) {
    SEC_1(1, "1s"),
    SEC_2(2, "2s"),
    SEC_5(5, "5s"),
    SEC_10(10, "10s");

    fun next(): TimeLapseInterval = when (this) {
        SEC_1 -> SEC_2
        SEC_2 -> SEC_5
        SEC_5 -> SEC_10
        SEC_10 -> SEC_1
    }
}

enum class CameraLens(val selector: CameraSelector) {
    BACK(CameraSelector.DEFAULT_BACK_CAMERA),
    FRONT(CameraSelector.DEFAULT_FRONT_CAMERA);

    fun toggle(): CameraLens = if (this == BACK) FRONT else BACK
}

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

enum class VideoQualityOption(val quality: Quality, val label: String) {
    UHD(Quality.UHD, "4K"),
    FHD(Quality.FHD, "1080p"),
    HD(Quality.HD, "720p"),
    SD(Quality.SD, "480p");

    companion object {
        fun fromQuality(quality: Quality): VideoQualityOption? = when (quality) {
            Quality.UHD -> UHD
            Quality.FHD -> FHD
            Quality.HD -> HD
            Quality.SD -> SD
            else -> null
        }
    }
}

enum class VideoFpsOption(val fps: Int, val label: String) {
    FPS_30(30, "30fps"),
    FPS_60(60, "60fps")
}

enum class RecordingState {
    IDLE,
    RECORDING,
    PAUSED
}

data class LastCapturedMedia(
    val uri: Uri,
    val isVideo: Boolean
)

data class CameraHardwareCapabilities(
    val hasFlash: Boolean = false,
    val hasBackCamera: Boolean = true,
    val hasFrontCamera: Boolean = false,
    val minZoomRatio: Float = 1f,
    val maxZoomRatio: Float = 1f,
    val isZoomSupported: Boolean = false,
    val supportedVideoQualities: List<VideoQualityOption> = listOf(VideoQualityOption.FHD, VideoQualityOption.HD),
    val supportedVideoFps: List<VideoFpsOption> = listOf(VideoFpsOption.FPS_30),
    val maxSupportedFps: Int = 30,
    val isVideoStabilizationSupported: Boolean = false,
    val isHdrSupported: Boolean = false,
    val isNightExtensionSupported: Boolean = false,
    val isPortraitSupported: Boolean = false,
    val isMacroSupported: Boolean = false,
    val isSlowMotionSupported: Boolean = false,
    val proCapabilities: ProHardwareCapabilities = ProHardwareCapabilities()
) {
    val availableModes: List<CaptureMode>
        get() = buildList {
            add(CaptureMode.PHOTO)
            add(CaptureMode.VIDEO)
            add(CaptureMode.FUNNY)
            add(CaptureMode.PRO)
            add(CaptureMode.NIGHT)
            if (isPortraitSupported) add(CaptureMode.PORTRAIT)
            if (isMacroSupported) add(CaptureMode.MACRO)
            if (isSlowMotionSupported) add(CaptureMode.SLOW_MO)
            add(CaptureMode.TIME_LAPSE)
            add(CaptureMode.PANORAMA)
        }
}

data class CameraUiState(
    val captureMode: CaptureMode = CaptureMode.PHOTO,
    val cameraLens: CameraLens = CameraLens.BACK,
    val isCameraReady: Boolean = false,
    val isCapturing: Boolean = false,
    val flashOption: FlashOption = FlashOption.AUTO,
    val isTorchEnabled: Boolean = false,
    val isHdrEnabled: Boolean = false,
    val currentZoomRatio: Float = 1f,
    val videoQuality: VideoQualityOption = VideoQualityOption.FHD,
    val videoFps: VideoFpsOption = VideoFpsOption.FPS_30,
    val isStabilizationEnabled: Boolean = false,
    val recordingState: RecordingState = RecordingState.IDLE,
    val recordingDurationSec: Long = 0L,
    val timerOption: TimerOption = TimerOption.OFF,
    val countdownSeconds: Int = 0,
    val gridMode: GridMode = GridMode.OFF,
    val isLevelEnabled: Boolean = false,
    val aspectRatio: AspectRatioOption = AspectRatioOption.RATIO_4_3,
    val isBurstModeEnabled: Boolean = false,
    val isBurstCapturing: Boolean = false,
    val funnyEffect: FunnyEffect = FunnyEffect.BULGE,
    val funnyIntensity: Float = 0.65f,
    val memeTopText: String = "WHEN CAMERA OPENS...",
    val memeBottomText: String = "ME LOOKING LIKE THIS",
    val macroFocusFraction: Float = 0.85f,
    val timeLapseInterval: TimeLapseInterval = TimeLapseInterval.SEC_2,
    val isTimeLapseRunning: Boolean = false,
    val timeLapseFramesCaptured: Int = 0,
    val isEncodingTimeLapse: Boolean = false,
    val isPanoramaCapturing: Boolean = false,
    val panoramaFrameCount: Int = 0,
    val isStitchingPanorama: Boolean = false,
    val proSettings: ProManualSettings = ProManualSettings(),
    val selectedProTab: ProControlTab = ProControlTab.EV,
    val isProPanelExpanded: Boolean = true,
    val capabilities: CameraHardwareCapabilities = CameraHardwareCapabilities(),
    val lastCapturedMedia: LastCapturedMedia? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)
