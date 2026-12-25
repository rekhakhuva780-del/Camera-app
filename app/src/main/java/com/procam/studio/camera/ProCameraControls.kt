package com.procam.studio.camera

import android.hardware.camera2.CameraMetadata

enum class GridMode(val label: String) {
    OFF("OFF"),
    GRID_3X3("3x3"),
    GRID_4X4("4x4");

    fun next(): GridMode = when (this) {
        OFF -> GRID_3X3
        GRID_3X3 -> GRID_4X4
        GRID_4X4 -> OFF
    }
}

enum class TimerOption(val seconds: Int, val label: String) {
    OFF(0, "OFF"),
    SEC_3(3, "3s"),
    SEC_5(5, "5s"),
    SEC_10(10, "10s");

    fun next(): TimerOption = when (this) {
        OFF -> SEC_3
        SEC_3 -> SEC_5
        SEC_5 -> SEC_10
        SEC_10 -> OFF
    }
}

enum class AspectRatioOption(val label: String) {
    RATIO_4_3("4:3"),
    RATIO_16_9("16:9"),
    RATIO_1_1("1:1"),
    FULL("FULL");

    fun next(): AspectRatioOption = when (this) {
        RATIO_4_3 -> RATIO_16_9
        RATIO_16_9 -> RATIO_1_1
        RATIO_1_1 -> FULL
        FULL -> RATIO_4_3
    }
}

enum class WhiteBalanceMode(val camera2Value: Int, val label: String) {
    AUTO(CameraMetadata.CONTROL_AWB_MODE_AUTO, "Auto"),
    DAYLIGHT(CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT, "Daylight"),
    CLOUDY(CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT, "Cloudy"),
    INCANDESCENT(CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT, "Tungsten"),
    FLUORESCENT(CameraMetadata.CONTROL_AWB_MODE_FLUORESCENT, "Fluor");

    companion object {
        fun fromCamera2Value(value: Int): WhiteBalanceMode? =
            entries.firstOrNull { it.camera2Value == value }
    }
}

enum class ProControlTab(val label: String) {
    EV("EV"),
    ISO("ISO"),
    SHUTTER("S"),
    FOCUS("MF"),
    WB("WB")
}

data class ProHardwareCapabilities(
    val isExposureCompSupported: Boolean = false,
    val minEvIndex: Int = 0,
    val maxEvIndex: Int = 0,
    val evStep: Float = 0f,
    val isIsoSupported: Boolean = false,
    val minIso: Int = 100,
    val maxIso: Int = 100,
    val isShutterSpeedSupported: Boolean = false,
    val minExposureTimeNs: Long = 0L,
    val maxExposureTimeNs: Long = 0L,
    val isManualFocusSupported: Boolean = false,
    val minFocusDistance: Float = 0f,
    val supportedWhiteBalances: List<WhiteBalanceMode> = listOf(WhiteBalanceMode.AUTO),
    val isRawSupported: Boolean = false
)

data class ProManualSettings(
    val evIndex: Int = 0,
    val manualIso: Int? = null, // null = Auto
    val manualShutterNs: Long? = null, // null = Auto
    val manualFocusDistance: Float? = null, // null = Auto Focus
    val whiteBalance: WhiteBalanceMode = WhiteBalanceMode.AUTO,
    val isRawEnabled: Boolean = false
)

fun formatShutterSpeed(exposureTimeNs: Long?): String {
    if (exposureTimeNs == null || exposureTimeNs <= 0L) return "AUTO"
    val seconds = exposureTimeNs / 1_000_000_000.0
    return if (seconds >= 0.5) {
        String.format(java.util.Locale.US, "%.1fs", seconds)
    } else {
        val denominator = (1.0 / seconds).toInt().coerceAtLeast(1)
        "1/${denominator}s"
    }
}
