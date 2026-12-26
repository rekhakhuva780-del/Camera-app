package com.procam.studio.collage

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.procam.studio.settings.SettingsRepository
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

data class CollageSlot(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

enum class CollageLayout(
    val label: String,
    val slotCount: Int,
    val slots: List<CollageSlot>
) {
    TWO_VERTICAL(
        "2 Side",
        2,
        listOf(
            CollageSlot(0f, 0f, 0.5f, 1f),
            CollageSlot(0.5f, 0f, 1f, 1f)
        )
    ),
    TWO_HORIZONTAL(
        "2 Stack",
        2,
        listOf(
            CollageSlot(0f, 0f, 1f, 0.5f),
            CollageSlot(0f, 0.5f, 1f, 1f)
        )
    ),
    THREE_TOP_BIG(
        "3 Hero",
        3,
        listOf(
            CollageSlot(0f, 0f, 1f, 0.55f),
            CollageSlot(0f, 0.55f, 0.5f, 1f),
            CollageSlot(0.5f, 0.55f, 1f, 1f)
        )
    ),
    THREE_LEFT_BIG(
        "3 Split",
        3,
        listOf(
            CollageSlot(0f, 0f, 0.55f, 1f),
            CollageSlot(0.55f, 0f, 1f, 0.5f),
            CollageSlot(0.55f, 0.5f, 1f, 1f)
        )
    ),
    THREE_COLUMNS(
        "3 Cols",
        3,
        listOf(
            CollageSlot(0f, 0f, 0.333f, 1f),
            CollageSlot(0.333f, 0f, 0.666f, 1f),
            CollageSlot(0.666f, 0f, 1f, 1f)
        )
    ),
    FOUR_GRID(
        "4 Grid",
        4,
        listOf(
            CollageSlot(0f, 0f, 0.5f, 0.5f),
            CollageSlot(0.5f, 0f, 1f, 0.5f),
            CollageSlot(0f, 0.5f, 0.5f, 1f),
            CollageSlot(0.5f, 0.5f, 1f, 1f)
        )
    ),
    FOUR_TOP_BIG(
        "4 Banner",
        4,
        listOf(
            CollageSlot(0f, 0f, 1f, 0.58f),
            CollageSlot(0f, 0.58f, 0.333f, 1f),
            CollageSlot(0.333f, 0.58f, 0.666f, 1f),
            CollageSlot(0.666f, 0.58f, 1f, 1f)
        )
    )
}

enum class CollageAspect(val label: String, val widthRatio: Float, val heightRatio: Float) {
    SQUARE("1:1", 1f, 1f),
    PORTRAIT("4:5", 4f, 5f),
    WIDE("16:9", 16f, 9f)
}

object CollageGenerator {

    fun createAndSaveCollage(
        context: Context,
        uris: List<Uri?>,
        layout: CollageLayout,
        aspect: CollageAspect,
        spacingPxFraction: Float,
        cornerRadiusFraction: Float,
        backgroundColorArgb: Int
    ): Uri? {
        val baseSize = 1800
        val outW: Int
        val outH: Int
        if (aspect.widthRatio >= aspect.heightRatio) {
            outW = baseSize
            outH = (baseSize * (aspect.heightRatio / aspect.widthRatio)).roundToInt()
        } else {
            outH = baseSize
            outW = (baseSize * (aspect.widthRatio / aspect.heightRatio)).roundToInt()
        }

        val result = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawColor(backgroundColorArgb)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val halfGap = (spacingPxFraction * baseSize * 0.014f).coerceIn(0f, 44f)
        val cornerPx = (cornerRadiusFraction * baseSize * 0.045f).coerceIn(0f, 90f)

        layout.slots.forEachIndexed { index, slot ->
            val uri = uris.getOrNull(index) ?: return@forEachIndexed
            val left = slot.left * outW + halfGap
            val top = slot.top * outH + halfGap
            val right = slot.right * outW - halfGap
            val bottom = slot.bottom * outH - halfGap
            if (right <= left || bottom <= top) return@forEachIndexed

            val slotRect = RectF(left, top, right, bottom)
            val bmp = loadOrientedBitmap(context, uri, maxDim = 1400) ?: return@forEachIndexed

            val srcRect = centerCropSrcRect(bmp.width, bmp.height, slotRect.width(), slotRect.height())
            canvas.save()
            val clipPath = Path().apply {
                addRoundRect(slotRect, cornerPx, cornerPx, Path.Direction.CW)
            }
            canvas.clipPath(clipPath)
            canvas.drawBitmap(bmp, srcRect, slotRect, paint)
            canvas.restore()
            bmp.recycle()
        }

        val savedUri = saveToMediaStore(context, result)
        result.recycle()
        return savedUri
    }

    private fun centerCropSrcRect(srcW: Int, srcH: Int, dstW: Float, dstH: Float): Rect {
        val srcAspect = srcW.toFloat() / srcH.coerceAtLeast(1)
        val dstAspect = dstW / dstH.coerceAtLeast(1f)
        return if (srcAspect > dstAspect) {
            val cropW = (srcH * dstAspect).roundToInt().coerceIn(1, srcW)
            val left = (srcW - cropW) / 2
            Rect(left, 0, left + cropW, srcH)
        } else {
            val cropH = (srcW / dstAspect).roundToInt().coerceIn(1, srcH)
            val top = (srcH - cropH) / 2
            Rect(0, top, srcW, top + cropH)
        }
    }

    private fun loadOrientedBitmap(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > maxDim * 2) sample *= 2

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return null

            val orientation = context.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL

            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            }
            if (!matrix.isIdentity) {
                Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also {
                    if (it != raw) raw.recycle()
                }
            } else {
                raw
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun saveToMediaStore(context: Context, bitmap: Bitmap): Uri? {
        val settings = SettingsRepository.getInstance(context).settings.value
        val name = "COLLAGE_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())}"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, settings.saveLocation.photoPath)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return try {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, settings.imageQuality.qualityPercent, out)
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
