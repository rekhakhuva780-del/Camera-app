package com.procam.studio.scanner

import java.util.UUID

data class NormPoint(
    val x: Float,
    val y: Float
)

data class DocQuad(
    val topLeft: NormPoint = NormPoint(0.08f, 0.08f),
    val topRight: NormPoint = NormPoint(0.92f, 0.08f),
    val bottomRight: NormPoint = NormPoint(0.92f, 0.92f),
    val bottomLeft: NormPoint = NormPoint(0.08f, 0.92f)
) {
    fun isFullFrame(): Boolean =
        topLeft.x <= 0.01f && topLeft.y <= 0.01f &&
            topRight.x >= 0.99f && topRight.y <= 0.01f &&
            bottomRight.x >= 0.99f && bottomRight.y >= 0.99f &&
            bottomLeft.x <= 0.01f && bottomLeft.y >= 0.99f

    companion object {
        fun fullFrame(): DocQuad = DocQuad(
            topLeft = NormPoint(0f, 0f),
            topRight = NormPoint(1f, 0f),
            bottomRight = NormPoint(1f, 1f),
            bottomLeft = NormPoint(0f, 1f)
        )
    }
}

enum class DocEnhanceMode(val label: String) {
    ORIGINAL_COLOR("Original"),
    AUTO_ENHANCE("Auto Enhance"),
    BLACK_AND_WHITE("B&W"),
    GRAYSCALE("Grayscale"),
    MAGIC_COLOR("Magic Color"),
    TEXT_ENHANCE("Text Enhance")
}

data class DocPageEditState(
    val quad: DocQuad = DocQuad.fullFrame(),
    val enhanceMode: DocEnhanceMode = DocEnhanceMode.AUTO_ENHANCE,
    val brightness: Float = 0f,       // -100..100
    val contrast: Float = 0f,         // -100..100
    val sharpness: Float = 0f,        // 0..100
    val shadowRemoval: Float = 0f,    // 0..100
    val backgroundWhiten: Float = 0f, // 0..100
    val rotationDegrees: Int = 0
)

data class ScannedPage(
    val id: String = UUID.randomUUID().toString(),
    val originalPath: String,
    val processedPath: String,
    val editState: DocPageEditState = DocPageEditState()
)

data class ScannedDocument(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val pages: List<ScannedPage> = emptyList()
)

enum class PdfPageSize(val label: String, val widthPt: Int, val heightPt: Int) {
    A4("A4", 595, 842),
    LETTER("Letter", 612, 792),
    ORIGINAL("Original Size", 0, 0)
}

enum class PdfCompression(val label: String, val jpegQuality: Int, val maxDim: Int) {
    HIGH("High Quality", 92, 2200),
    MEDIUM("Balanced", 78, 1600),
    COMPACT("Small File", 60, 1150)
}

enum class DocSortOrder(val label: String) {
    DATE_DESC("Newest First"),
    DATE_ASC("Oldest First"),
    NAME_ASC("Name (A–Z)"),
    NAME_DESC("Name (Z–A)")
}
