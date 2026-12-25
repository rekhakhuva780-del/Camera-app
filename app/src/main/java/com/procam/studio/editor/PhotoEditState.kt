package com.procam.studio.editor

enum class EditorTab(val label: String) {
    ADJUST("ADJUST"),
    FILTERS("FILTERS"),
    CROP("CROP")
}

enum class AdjustTool(
    val label: String,
    val min: Float,
    val max: Float
) {
    EXPOSURE("Exposure", -100f, 100f),
    BRIGHTNESS("Brightness", -100f, 100f),
    CONTRAST("Contrast", -100f, 100f),
    HIGHLIGHTS("Highlights", -100f, 100f),
    SHADOWS("Shadows", -100f, 100f),
    SATURATION("Saturation", -100f, 100f),
    TEMPERATURE("Temp", -100f, 100f),
    TINT("Tint", -100f, 100f),
    SHARPNESS("Sharpness", 0f, 100f)
}

enum class PhotoFilter(val label: String) {
    ORIGINAL("Original"),
    VIVID("Vivid"),
    WARM("Warm"),
    COOL("Cool"),
    BW("B&W"),
    NOIR("Noir"),
    VINTAGE("Vintage"),
    MATTE("Matte")
}

data class CropRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f
) {
    fun isFull(): Boolean = left <= 0.001f && top <= 0.001f && right >= 0.999f && bottom >= 0.999f
}

data class PhotoEditParams(
    val exposure: Float = 0f,
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val saturation: Float = 0f,
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val sharpness: Float = 0f,
    val rotationDegrees: Int = 0,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val cropRect: CropRect = CropRect(),
    val filter: PhotoFilter = PhotoFilter.ORIGINAL
) {
    fun isModified(): Boolean = this != PhotoEditParams()

    fun getToolValue(tool: AdjustTool): Float = when (tool) {
        AdjustTool.EXPOSURE -> exposure
        AdjustTool.BRIGHTNESS -> brightness
        AdjustTool.CONTRAST -> contrast
        AdjustTool.HIGHLIGHTS -> highlights
        AdjustTool.SHADOWS -> shadows
        AdjustTool.SATURATION -> saturation
        AdjustTool.TEMPERATURE -> temperature
        AdjustTool.TINT -> tint
        AdjustTool.SHARPNESS -> sharpness
    }

    fun withToolValue(tool: AdjustTool, value: Float): PhotoEditParams = when (tool) {
        AdjustTool.EXPOSURE -> copy(exposure = value)
        AdjustTool.BRIGHTNESS -> copy(brightness = value)
        AdjustTool.CONTRAST -> copy(contrast = value)
        AdjustTool.HIGHLIGHTS -> copy(highlights = value)
        AdjustTool.SHADOWS -> copy(shadows = value)
        AdjustTool.SATURATION -> copy(saturation = value)
        AdjustTool.TEMPERATURE -> copy(temperature = value)
        AdjustTool.TINT -> copy(tint = value)
        AdjustTool.SHARPNESS -> copy(sharpness = value)
    }
}
