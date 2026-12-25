package com.procam.studio.editor

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

object PhotoProcessor {

    fun loadOrientedBitmap(context: Context, uri: Uri, maxDimension: Int): Bitmap? {
        return try {
            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOptions)
            }
            if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) return null

            var sampleSize = 1
            val longest = max(boundsOptions.outWidth, boundsOptions.outHeight)
            while (longest / sampleSize > maxDimension * 2) {
                sampleSize *= 2
            }

            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val rawBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return null

            val exifOrientation = context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL

            val matrix = Matrix()
            when (exifOrientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            }

            val rotated = if (!matrix.isIdentity) {
                Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true).also {
                    if (it != rawBitmap) rawBitmap.recycle()
                }
            } else {
                rawBitmap
            }

            val maxCurrent = max(rotated.width, rotated.height)
            if (maxCurrent > maxDimension) {
                val scale = maxDimension.toFloat() / maxCurrent.toFloat()
                val targetW = (rotated.width * scale).roundToInt().coerceAtLeast(1)
                val targetH = (rotated.height * scale).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(rotated, targetW, targetH, true).also {
                    if (it != rotated) rotated.recycle()
                }
            } else {
                rotated
            }
        } catch (_: Exception) {
            null
        }
    }

    fun applyEdits(source: Bitmap, params: PhotoEditParams, applyCrop: Boolean): Bitmap {
        // 1. Apply rotation & flip
        var working = applyGeometry(source, params.rotationDegrees, params.flipHorizontal, params.flipVertical)

        // 2. Apply crop if requested
        if (applyCrop && !params.cropRect.isFull()) {
            val cropX = (params.cropRect.left * working.width).roundToInt().coerceIn(0, working.width - 1)
            val cropY = (params.cropRect.top * working.height).roundToInt().coerceIn(0, working.height - 1)
            val cropRight = (params.cropRect.right * working.width).roundToInt().coerceIn(cropX + 1, working.width)
            val cropBottom = (params.cropRect.bottom * working.height).roundToInt().coerceIn(cropY + 1, working.height)
            val cropped = Bitmap.createBitmap(working, cropX, cropY, cropRight - cropX, cropBottom - cropY)
            if (working != source) working.recycle()
            working = cropped
        }

        // 3. Apply ColorMatrix (Exposure, Brightness, Contrast, Saturation, Temp, Tint, Filter)
        val colorBitmap = Bitmap.createBitmap(working.width, working.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(colorBitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.colorFilter = ColorMatrixColorFilter(buildColorMatrix(params))
        canvas.drawBitmap(working, 0f, 0f, paint)
        if (working != source) working.recycle()
        working = colorBitmap

        // 4. Pixel-level Highlights & Shadows (only if non-zero)
        if (abs(params.highlights) > 0.5f || abs(params.shadows) > 0.5f) {
            applyHighlightsAndShadows(working, params.highlights / 100f, params.shadows / 100f)
        }

        // 5. Pixel-level Sharpness (3x3 unsharp mask, only if > 0)
        if (params.sharpness > 0.5f) {
            val sharpened = applySharpness(working, params.sharpness / 100f)
            working.recycle()
            working = sharpened
        }

        return working
    }

    /**
     * Auto-detects uniform dark/white borders or applies a clean balanced frame crop.
     */
    fun computeAutoCrop(source: Bitmap, rotationDegrees: Int, flipH: Boolean, flipV: Boolean): CropRect {
        val oriented = applyGeometry(source, rotationDegrees, flipH, flipV)
        val w = oriented.width
        val h = oriented.height
        val pixels = IntArray(w * h)
        oriented.getPixels(pixels, 0, w, 0, 0, w, h)
        if (oriented != source) oriented.recycle()

        fun rowHasContent(y: Int): Boolean {
            val offset = y * w
            var minL = 255
            var maxL = 0
            val step = max(1, w / 64)
            var x = 0
            while (x < w) {
                val c = pixels[offset + x]
                val lum = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
                if (lum < minL) minL = lum
                if (lum > maxL) maxL = lum
                x += step
            }
            return (maxL - minL) > 22
        }

        fun colHasContent(x: Int): Boolean {
            var minL = 255
            var maxL = 0
            val step = max(1, h / 64)
            var y = 0
            while (y < h) {
                val c = pixels[y * w + x]
                val lum = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
                if (lum < minL) minL = lum
                if (lum > maxL) maxL = lum
                y += step
            }
            return (maxL - minL) > 22
        }

        var top = 0
        while (top < h / 3 && !rowHasContent(top)) top++
        var bottom = h - 1
        while (bottom > (h * 2) / 3 && !rowHasContent(bottom)) bottom--
        var left = 0
        while (left < w / 3 && !colHasContent(left)) left++
        var right = w - 1
        while (right > (w * 2) / 3 && !colHasContent(right)) right--

        val normLeft = (left.toFloat() / w).coerceIn(0f, 0.35f)
        val normTop = (top.toFloat() / h).coerceIn(0f, 0.35f)
        val normRight = ((right + 1).toFloat() / w).coerceIn(0.65f, 1f)
        val normBottom = ((bottom + 1).toFloat() / h).coerceIn(0.65f, 1f)

        // If no outer border was found, apply a gentle 5% edge-tightening auto crop
        return if (normLeft < 0.02f && normTop < 0.02f && normRight > 0.98f && normBottom > 0.98f) {
            CropRect(0.05f, 0.05f, 0.95f, 0.95f)
        } else {
            CropRect(normLeft, normTop, normRight, normBottom)
        }
    }

    fun saveEditedBitmap(context: Context, bitmap: Bitmap): Uri? {
        val name = "EDIT_${SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(System.currentTimeMillis())}"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ProCamStudio")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return try {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                context.contentResolver.update(uri, done, null, null)
            }
            uri
        } catch (_: Exception) {
            context.contentResolver.delete(uri, null, null)
            null
        }
    }

    private fun applyGeometry(source: Bitmap, rotationDegrees: Int, flipH: Boolean, flipV: Boolean): Bitmap {
        val normalizedRot = ((rotationDegrees % 360) + 360) % 360
        if (normalizedRot == 0 && !flipH && !flipV) return source

        val matrix = Matrix()
        if (normalizedRot != 0) {
            matrix.postRotate(normalizedRot.toFloat())
        }
        val sx = if (flipH) -1f else 1f
        val sy = if (flipV) -1f else 1f
        if (flipH || flipV) {
            matrix.postScale(sx, sy)
        }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    private fun buildColorMatrix(params: PhotoEditParams): ColorMatrix {
        val combined = ColorMatrix()

        // Exposure (multiplicative stops)
        if (abs(params.exposure) > 0.5f) {
            val gain = 2.0.pow((params.exposure / 100.0) * 1.5).toFloat()
            combined.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        gain, 0f, 0f, 0f, 0f,
                        0f, gain, 0f, 0f, 0f,
                        0f, 0f, gain, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }

        // Brightness (additive offset)
        if (abs(params.brightness) > 0.5f) {
            val b = params.brightness * 1.2f
            combined.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        1f, 0f, 0f, 0f, b,
                        0f, 1f, 0f, 0f, b,
                        0f, 0f, 1f, 0f, b,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }

        // Contrast
        if (abs(params.contrast) > 0.5f) {
            val scale = 1f + (params.contrast / 100f) * 0.8f
            val translate = (-0.5f * scale + 0.5f) * 255f
            combined.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        scale, 0f, 0f, 0f, translate,
                        0f, scale, 0f, 0f, translate,
                        0f, 0f, scale, 0f, translate,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }

        // Saturation
        if (abs(params.saturation) > 0.5f) {
            val satMatrix = ColorMatrix()
            satMatrix.setSaturation((1f + params.saturation / 100f).coerceIn(0f, 2.5f))
            combined.postConcat(satMatrix)
        }

        // Temperature (Warm = +R -B, Cool = -R +B) & Tint (+G / -G)
        if (abs(params.temperature) > 0.5f || abs(params.tint) > 0.5f) {
            val tempShift = params.temperature * 0.45f
            val tintShift = params.tint * 0.35f
            combined.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        1f, 0f, 0f, 0f, tempShift,
                        0f, 1f, 0f, 0f, tintShift,
                        0f, 0f, 1f, 0f, -tempShift,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }

        // Preset Filter
        when (params.filter) {
            PhotoFilter.ORIGINAL -> Unit
            PhotoFilter.VIVID -> {
                val sat = ColorMatrix().apply { setSaturation(1.38f) }
                combined.postConcat(sat)
                combined.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            1.08f, 0f, 0f, 0f, -8f,
                            0f, 1.08f, 0f, 0f, -8f,
                            0f, 0f, 1.08f, 0f, -8f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
            PhotoFilter.WARM -> {
                combined.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            1.12f, 0f, 0f, 0f, 12f,
                            0f, 1.03f, 0f, 0f, 4f,
                            0f, 0f, 0.88f, 0f, -10f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
            PhotoFilter.COOL -> {
                combined.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            0.88f, 0f, 0f, 0f, -8f,
                            0f, 1.0f, 0f, 0f, 2f,
                            0f, 0f, 1.15f, 0f, 14f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
            PhotoFilter.BW -> {
                val bw = ColorMatrix().apply { setSaturation(0f) }
                combined.postConcat(bw)
            }
            PhotoFilter.NOIR -> {
                val bw = ColorMatrix().apply { setSaturation(0f) }
                combined.postConcat(bw)
                combined.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            1.35f, 0f, 0f, 0f, -45f,
                            0f, 1.35f, 0f, 0f, -45f,
                            0f, 0f, 1.35f, 0f, -45f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
            PhotoFilter.VINTAGE -> {
                combined.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            0.95f, 0.25f, 0.12f, 0f, 10f,
                            0.12f, 0.88f, 0.12f, 0f, 6f,
                            0.08f, 0.14f, 0.72f, 0f, -4f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
            PhotoFilter.MATTE -> {
                combined.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            0.9f, 0f, 0f, 0f, 22f,
                            0f, 0.9f, 0f, 0f, 20f,
                            0f, 0f, 0.92f, 0f, 24f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
        }

        return combined
    }

    private fun applyHighlightsAndShadows(bitmap: Bitmap, highlights: Float, shadows: Float) {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        for (i in pixels.indices) {
            val c = pixels[i]
            val a = Color.alpha(c)
            var r = Color.red(c)
            var g = Color.green(c)
            var b = Color.blue(c)

            val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
            var delta = 0f

            if (highlights != 0f && lum > 0.5f) {
                val weight = ((lum - 0.5f) / 0.5f)
                delta += highlights * weight * weight * 75f
            }
            if (shadows != 0f && lum < 0.5f) {
                val weight = ((0.5f - lum) / 0.5f)
                delta += shadows * weight * weight * 75f
            }

            if (delta != 0f) {
                val d = delta.roundToInt()
                r = (r + d).coerceIn(0, 255)
                g = (g + d).coerceIn(0, 255)
                b = (b + d).coerceIn(0, 255)
                pixels[i] = Color.argb(a, r, g, b)
            }
        }

        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun applySharpness(source: Bitmap, amount: Float): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        val dst = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        System.arraycopy(src, 0, dst, 0, src.size)

        val strength = amount * 1.4f
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                val c = src[idx]
                val up = src[idx - w]
                val dn = src[idx + w]
                val lt = src[idx - 1]
                val rt = src[idx + 1]

                val blurR = (Color.red(up) + Color.red(dn) + Color.red(lt) + Color.red(rt)) / 4
                val blurG = (Color.green(up) + Color.green(dn) + Color.green(lt) + Color.green(rt)) / 4
                val blurB = (Color.blue(up) + Color.blue(dn) + Color.blue(lt) + Color.blue(rt)) / 4

                val r = (Color.red(c) + ((Color.red(c) - blurR) * strength).roundToInt()).coerceIn(0, 255)
                val g = (Color.green(c) + ((Color.green(c) - blurG) * strength).roundToInt()).coerceIn(0, 255)
                val b = (Color.blue(c) + ((Color.blue(c) - blurB) * strength).roundToInt()).coerceIn(0, 255)
                dst[idx] = Color.argb(Color.alpha(c), r, g, b)
            }
        }

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(dst, 0, w, 0, 0, w, h)
        }
    }
}
