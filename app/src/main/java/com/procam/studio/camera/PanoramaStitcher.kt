package com.procam.studio.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object PanoramaStitcher {

    fun stitchAndSave(context: Context, frameFiles: List<File>): Uri? {
        if (frameFiles.size < 2) return null

        val bitmaps = frameFiles.mapNotNull { decodeScaledFrame(it, targetHeight = 1200) }
        if (bitmaps.size < 2) {
            bitmaps.forEach { it.recycle() }
            return null
        }

        return try {
            var stitched = bitmaps[0]
            for (i in 1 until bitmaps.size) {
                val next = bitmaps[i]
                val overlapPx = findBestHorizontalOverlap(stitched, next)
                val merged = blendHorizontally(stitched, next, overlapPx)
                if (stitched != bitmaps[0]) stitched.recycle()
                next.recycle()
                stitched = merged
            }
            bitmaps[0].recycle()

            val uri = savePanoramaToMediaStore(context, stitched)
            stitched.recycle()
            uri
        } catch (_: Exception) {
            bitmaps.forEach { if (!it.isRecycled) it.recycle() }
            null
        }
    }

    private fun findBestHorizontalOverlap(left: Bitmap, right: Bitmap): Int {
        val h = minOf(left.height, right.height)
        val minOverlap = (right.width * 0.12f).roundToInt().coerceAtLeast(16)
        val maxOverlap = (right.width * 0.35f).roundToInt().coerceAtMost(minOf(left.width, right.width) - 16)
        if (maxOverlap <= minOverlap) return minOverlap

        var bestOverlap = (minOverlap + maxOverlap) / 2
        var bestScore = Long.MAX_VALUE

        val yStep = (h / 40).coerceAtLeast(4)
        val xStep = 6

        var overlap = minOverlap
        while (overlap <= maxOverlap) {
            var diffSum = 0L
            var samples = 0
            var x = 0
            while (x < overlap) {
                val lx = left.width - overlap + x
                var y = h / 8
                while (y < (h * 7) / 8) {
                    val c1 = left.getPixel(lx, y)
                    val c2 = right.getPixel(x, y)
                    diffSum += abs(Color.red(c1) - Color.red(c2)) +
                        abs(Color.green(c1) - Color.green(c2)) +
                        abs(Color.blue(c1) - Color.blue(c2))
                    samples++
                    y += yStep
                }
                x += xStep
            }
            val avgDiff = if (samples > 0) diffSum / samples else Long.MAX_VALUE
            if (avgDiff < bestScore) {
                bestScore = avgDiff
                bestOverlap = overlap
            }
            overlap += 8
        }
        return bestOverlap
    }

    private fun blendHorizontally(left: Bitmap, right: Bitmap, overlapPx: Int): Bitmap {
        val height = minOf(left.height, right.height)
        val clampedOverlap = overlapPx.coerceIn(8, minOf(left.width, right.width) / 2)
        val outWidth = left.width + right.width - clampedOverlap

        val result = Bitmap.createBitmap(outWidth, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawBitmap(left, 0f, 0f, null)
        canvas.drawBitmap(right, (left.width - clampedOverlap).toFloat(), 0f, null)

        // Smooth linear alpha feathering across the overlap seam
        val seamStart = left.width - clampedOverlap
        val leftStrip = IntArray(clampedOverlap * height)
        val rightStrip = IntArray(clampedOverlap * height)
        val blendedStrip = IntArray(clampedOverlap * height)

        left.getPixels(leftStrip, 0, clampedOverlap, seamStart, 0, clampedOverlap, height)
        right.getPixels(rightStrip, 0, clampedOverlap, 0, 0, clampedOverlap, height)

        for (y in 0 until height) {
            val rowOffset = y * clampedOverlap
            for (x in 0 until clampedOverlap) {
                val t = x.toFloat() / (clampedOverlap - 1).coerceAtLeast(1)
                val inv = 1f - t
                val c1 = leftStrip[rowOffset + x]
                val c2 = rightStrip[rowOffset + x]
                val r = (Color.red(c1) * inv + Color.red(c2) * t).roundToInt().coerceIn(0, 255)
                val g = (Color.green(c1) * inv + Color.green(c2) * t).roundToInt().coerceIn(0, 255)
                val b = (Color.blue(c1) * inv + Color.blue(c2) * t).roundToInt().coerceIn(0, 255)
                blendedStrip[rowOffset + x] = Color.argb(255, r, g, b)
            }
        }

        result.setPixels(blendedStrip, 0, clampedOverlap, seamStart, 0, clampedOverlap, height)
        return result
    }

    private fun decodeScaledFrame(file: File, targetHeight: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > targetHeight * 2) sample *= 2

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null

            val orientation = try {
                ExifInterface(file.absolutePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } catch (_: Exception) {
                ExifInterface.ORIENTATION_NORMAL
            }

            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            }
            val oriented = if (!matrix.isIdentity) {
                Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also {
                    if (it != raw) raw.recycle()
                }
            } else {
                raw
            }

            val scale = targetHeight.toFloat() / oriented.height.coerceAtLeast(1)
            val targetW = (oriented.width * scale).roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(oriented, targetW, targetHeight, true).also {
                if (it != oriented) oriented.recycle()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun savePanoramaToMediaStore(context: Context, bitmap: Bitmap): Uri? {
        val name = "PANO_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())}"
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
                bitmap.compress(Bitmap.CompressFormat.JPEG, 94, out)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                context.contentResolver.update(uri, done, null, null)
            }
            uri
        } catch (_: Exception) {
            context.contentResolver.delete(uri, null, null)
            null
        }
    }
}
