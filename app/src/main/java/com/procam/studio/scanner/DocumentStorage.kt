package com.procam.studio.scanner

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.min
import kotlin.math.roundToInt

object DocumentStorage {

    private const val DIR_NAME = "scanned_documents"
    private const val INDEX_FILE = "documents_index.json"

    private fun getDocsDir(context: Context): File {
        return File(context.filesDir, DIR_NAME).apply { if (!exists()) mkdirs() }
    }

    fun createPageFiles(context: Context, docId: String, pageId: String): Pair<File, File> {
        val docDir = File(getDocsDir(context), docId).apply { if (!exists()) mkdirs() }
        val orig = File(docDir, "${pageId}_orig.jpg")
        val proc = File(docDir, "${pageId}_proc.jpg")
        return orig to proc
    }

    fun saveBitmapToFile(bitmap: Bitmap, targetFile: File, quality: Int = 92): Boolean {
        return try {
            targetFile.parentFile?.mkdirs()
            FileOutputStream(targetFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun copyUriToFile(context: Context, uri: Uri, targetFile: File): Boolean {
        return try {
            targetFile.parentFile?.mkdirs()
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(targetFile).use { output ->
                    input.copyTo(output)
                }
            }
            targetFile.exists() && targetFile.length() > 0L
        } catch (_: Exception) {
            false
        }
    }

    fun loadDocuments(context: Context): List<ScannedDocument> {
        val indexFile = File(getDocsDir(context), INDEX_FILE)
        if (!indexFile.exists()) return emptyList()
        return try {
            val root = JSONArray(indexFile.readText())
            val docs = mutableListOf<ScannedDocument>()
            for (i in 0 until root.length()) {
                val obj = root.getJSONObject(i)
                val pagesArr = obj.optJSONArray("pages") ?: JSONArray()
                val pages = mutableListOf<ScannedPage>()
                for (j in 0 until pagesArr.length()) {
                    val p = pagesArr.getJSONObject(j)
                    val editObj = p.optJSONObject("edit") ?: JSONObject()
                    val quadObj = editObj.optJSONObject("quad")
                    val quad = if (quadObj != null) {
                        DocQuad(
                            topLeft = NormPoint(quadObj.optDouble("tlx", 0.0).toFloat(), quadObj.optDouble("tly", 0.0).toFloat()),
                            topRight = NormPoint(quadObj.optDouble("trx", 1.0).toFloat(), quadObj.optDouble("try", 0.0).toFloat()),
                            bottomRight = NormPoint(quadObj.optDouble("brx", 1.0).toFloat(), quadObj.optDouble("bry", 1.0).toFloat()),
                            bottomLeft = NormPoint(quadObj.optDouble("blx", 0.0).toFloat(), quadObj.optDouble("bly", 1.0).toFloat())
                        )
                    } else {
                        DocQuad.fullFrame()
                    }
                    val mode = try {
                        DocEnhanceMode.valueOf(editObj.optString("mode", DocEnhanceMode.AUTO_ENHANCE.name))
                    } catch (_: Exception) {
                        DocEnhanceMode.AUTO_ENHANCE
                    }
                    pages.add(
                        ScannedPage(
                            id = p.getString("id"),
                            originalPath = p.getString("originalPath"),
                            processedPath = p.getString("processedPath"),
                            editState = DocPageEditState(
                                quad = quad,
                                enhanceMode = mode,
                                brightness = editObj.optDouble("brightness", 0.0).toFloat(),
                                contrast = editObj.optDouble("contrast", 0.0).toFloat(),
                                sharpness = editObj.optDouble("sharpness", 0.0).toFloat(),
                                shadowRemoval = editObj.optDouble("shadow", 0.0).toFloat(),
                                backgroundWhiten = editObj.optDouble("whiten", 0.0).toFloat(),
                                rotationDegrees = editObj.optInt("rot", 0)
                            )
                        )
                    )
                }
                docs.add(
                    ScannedDocument(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
                        updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis()),
                        pages = pages
                    )
                )
            }
            docs
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveDocuments(context: Context, docs: List<ScannedDocument>) {
        val arr = JSONArray()
        docs.forEach { doc ->
            val obj = JSONObject().apply {
                put("id", doc.id)
                put("name", doc.name)
                put("createdAtMs", doc.createdAtMs)
                put("updatedAtMs", doc.updatedAtMs)
                val pagesArr = JSONArray()
                doc.pages.forEach { page ->
                    val q = page.editState.quad
                    val quadObj = JSONObject().apply {
                        put("tlx", q.topLeft.x); put("tly", q.topLeft.y)
                        put("trx", q.topRight.x); put("try", q.topRight.y)
                        put("brx", q.bottomRight.x); put("bry", q.bottomRight.y)
                        put("blx", q.bottomLeft.x); put("bly", q.bottomLeft.y)
                    }
                    val editObj = JSONObject().apply {
                        put("quad", quadObj)
                        put("mode", page.editState.enhanceMode.name)
                        put("brightness", page.editState.brightness)
                        put("contrast", page.editState.contrast)
                        put("sharpness", page.editState.sharpness)
                        put("shadow", page.editState.shadowRemoval)
                        put("whiten", page.editState.backgroundWhiten)
                        put("rot", page.editState.rotationDegrees)
                    }
                    pagesArr.put(
                        JSONObject().apply {
                            put("id", page.id)
                            put("originalPath", page.originalPath)
                            put("processedPath", page.processedPath)
                            put("edit", editObj)
                        }
                    )
                }
                put("pages", pagesArr)
            }
            arr.put(obj)
        }
        File(getDocsDir(context), INDEX_FILE).writeText(arr.toString())
    }

    fun deleteDocumentFiles(context: Context, docId: String) {
        val docDir = File(getDocsDir(context), docId)
        if (docDir.exists()) docDir.deleteRecursively()
    }

    /**
     * Builds a multi-page PDF into cacheDir and optionally saves a copy to Android Downloads.
     */
    fun generatePdf(
        context: Context,
        document: ScannedDocument,
        pageSize: PdfPageSize,
        compression: PdfCompression,
        saveToDownloads: Boolean
    ): File? {
        if (document.pages.isEmpty()) return null

        val safeName = document.name.trim().replace(Regex("[/\\\\:*?\"<>|]"), "_").ifBlank { "ScannedDoc" }
        val cachePdf = File(context.cacheDir, "${safeName}_${System.currentTimeMillis()}.pdf")
        val pdfDocument = PdfDocument()

        try {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            document.pages.forEachIndexed { idx, page ->
                val bmp = DocumentImageProcessor.loadOrientedBitmap(page.processedPath, compression.maxDim)
                    ?: DocumentImageProcessor.loadOrientedBitmap(page.originalPath, compression.maxDim)
                    ?: return@forEachIndexed

                val pageW = if (pageSize == PdfPageSize.ORIGINAL) bmp.width else pageSize.widthPt
                val pageH = if (pageSize == PdfPageSize.ORIGINAL) bmp.height else pageSize.heightPt

                val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create()
                val pdfPage = pdfDocument.startPage(pageInfo)
                val canvas = pdfPage.canvas
                canvas.drawColor(android.graphics.Color.WHITE)

                val margin = if (pageSize == PdfPageSize.ORIGINAL) 0 else 18
                val availW = (pageW - margin * 2).coerceAtLeast(1)
                val availH = (pageH - margin * 2).coerceAtLeast(1)
                val scale = min(availW.toFloat() / bmp.width, availH.toFloat() / bmp.height)
                val drawW = (bmp.width * scale).roundToInt()
                val drawH = (bmp.height * scale).roundToInt()
                val left = (pageW - drawW) / 2
                val top = (pageH - drawH) / 2

                canvas.drawBitmap(bmp, null, Rect(left, top, left + drawW, top + drawH), paint)
                pdfDocument.finishPage(pdfPage)
                bmp.recycle()
            }

            FileOutputStream(cachePdf).use { out ->
                pdfDocument.writeTo(out)
            }
            pdfDocument.close()

            if (saveToDownloads) {
                savePdfToDownloads(context, cachePdf, "$safeName.pdf")
            }
            return cachePdf
        } catch (_: Exception) {
            try { pdfDocument.close() } catch (_: Exception) {}
            if (cachePdf.exists()) cachePdf.delete()
            return null
        }
    }

    private fun savePdfToDownloads(context: Context, sourcePdf: File, fileName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/ProCamStudio/Documents")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return false
                FileInputStream(sourcePdf).use { input ->
                    context.contentResolver.openOutputStream(uri)?.use { output ->
                        input.copyTo(output)
                    }
                }
                val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                context.contentResolver.update(uri, done, null, null)
                true
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "ProCamStudio/Documents"
                )
                if (!dir.exists()) dir.mkdirs()
                sourcePdf.copyTo(File(dir, fileName), overwrite = true)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    fun exportDocumentPagesAsImages(
        context: Context,
        document: ScannedDocument,
        asPng: Boolean
    ): Int {
        var exportedCount = 0
        val safeName = document.name.trim().replace(Regex("[/\\\\:*?\"<>|]"), "_").ifBlank { "Scan" }
        val mime = if (asPng) "image/png" else "image/jpeg"
        val format = if (asPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        val ext = if (asPng) "png" else "jpg"

        document.pages.forEachIndexed { index, page ->
            val bmp = DocumentImageProcessor.loadOrientedBitmap(page.processedPath, 3000) ?: return@forEachIndexed
            val displayName = "${safeName}_page${index + 1}.$ext"
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ProCamStudio/Documents")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                try {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        bmp.compress(format, 95, out)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                        context.contentResolver.update(uri, done, null, null)
                    }
                    exportedCount++
                } catch (_: Exception) {
                    context.contentResolver.delete(uri, null, null)
                }
            }
            bmp.recycle()
        }
        return exportedCount
    }

    fun sharePdfFile(context: Context, pdfFile: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            pdfFile
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share PDF Document"))
    }
}
