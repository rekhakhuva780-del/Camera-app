package com.procam.studio.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.procam.studio.settings.AppSettings
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

enum class FunnyEffect(
    val label: String,
    val supportsIntensity: Boolean
) {
    BULGE("Bulge", true),
    PINCH("Pinch", true),
    SWIRL("Swirl", true),
    WAVE("Wave", true),
    MIRROR("Mirror", false),
    ALIEN("Alien", false),
    COMIC("Comic", false),
    WANTED("Wanted", false),
    JAIL("Jail", false),
    PARTY("Party", false)
}

object FunnyPhotoProcessor {

    fun applyFunnyEffectAndSave(
        context: Context,
        tempPhotoFile: File,
        effect: FunnyEffect,
        intensity: Float,
        isFrontCamera: Boolean,
        appSettings: AppSettings
    ): Uri? {
        return try {
            val source = decodeOrientedBitmap(tempPhotoFile, maxDim = 1800, mirrorHorizontal = isFrontCamera)
                ?: return null
            val processed = applyEffect(source, effect, intensity.coerceIn(0.2f, 1f))
            if (processed != source) source.recycle()

            val savedUri = saveFunnyBitmap(context, processed, appSettings)
            processed.recycle()
            savedUri
        } catch (_: Exception) {
            null
        } finally {
            if (tempPhotoFile.exists()) tempPhotoFile.delete()
        }
    }

    private fun applyEffect(source: Bitmap, effect: FunnyEffect, intensity: Float): Bitmap {
        return when (effect) {
            FunnyEffect.BULGE -> applyRadialWarp(source, isBulge = true, strength = intensity)
            FunnyEffect.PINCH -> applyRadialWarp(source, isBulge = false, strength = intensity)
            FunnyEffect.SWIRL -> applySwirl(source, strength = intensity)
            FunnyEffect.WAVE -> applyWave(source, strength = intensity)
            FunnyEffect.MIRROR -> applyMirrorSplit(source)
            FunnyEffect.ALIEN -> applyAlienColor(source)
            FunnyEffect.COMIC -> applyComicPoster(source)
            FunnyEffect.WANTED -> drawWantedFrame(source)
            FunnyEffect.JAIL -> drawJailBars(source)
            FunnyEffect.PARTY -> drawPartyProps(source)
        }
    }

    private fun applyRadialWarp(source: Bitmap, isBulge: Boolean, strength: Float): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        val dst = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)

        val cx = w / 2f
        val cy = h / 2f
        val radius = min(w, h) * 0.42f
        val power = if (isBulge) 1f + strength * 1.15f else 1f / (1f + strength * 1.15f)

        for (y in 0 until h) {
            val row = y * w
            val dy = y - cy
            for (x in 0 until w) {
                val dx = x - cx
                val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                if (dist < radius && dist > 0.001f) {
                    val norm = dist / radius
                    val mappedNorm = norm.toDouble().pow(power.toDouble()).toFloat()
                    val ratio = mappedNorm / norm
                    val sx = (cx + dx * ratio).roundToInt().coerceIn(0, w - 1)
                    val sy = (cy + dy * ratio).roundToInt().coerceIn(0, h - 1)
                    dst[row + x] = src[sy * w + sx]
                } else {
                    dst[row + x] = src[row + x]
                }
            }
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(dst, 0, w, 0, 0, w, h)
        }
    }

    private fun applySwirl(source: Bitmap, strength: Float): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        val dst = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)

        val cx = w / 2f
        val cy = h / 2f
        val radius = min(w, h) * 0.45f
        val maxAngle = strength * 3.2f

        for (y in 0 until h) {
            val row = y * w
            val dy = y - cy
            for (x in 0 until w) {
                val dx = x - cx
                val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                if (dist < radius) {
                    val factor = (radius - dist) / radius
                    val theta = factor * factor * maxAngle
                    val angle = atan2(dy.toDouble(), dx.toDouble()) + theta
                    val sx = (cx + dist * cos(angle)).roundToInt().coerceIn(0, w - 1)
                    val sy = (cy + dist * sin(angle)).roundToInt().coerceIn(0, h - 1)
                    dst[row + x] = src[sy * w + sx]
                } else {
                    dst[row + x] = src[row + x]
                }
            }
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(dst, 0, w, 0, 0, w, h)
        }
    }

    private fun applyWave(source: Bitmap, strength: Float): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        val dst = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)

        val amp = min(w, h) * 0.045f * strength
        val freq = (2.0 * Math.PI * 5.0) / h.coerceAtLeast(1)

        for (y in 0 until h) {
            val row = y * w
            val shiftX = (sin(y * freq) * amp).roundToInt()
            for (x in 0 until w) {
                val sx = (x + shiftX).coerceIn(0, w - 1)
                dst[row + x] = src[row + sx]
            }
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(dst, 0, w, 0, 0, w, h)
        }
    }

    private fun applyMirrorSplit(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        val dst = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)

        val half = w / 2
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until half) {
                val c = src[row + x]
                dst[row + x] = c
                val mirrorX = (w - 1 - x).coerceIn(0, w - 1)
                dst[row + mirrorX] = c
            }
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(dst, 0, w, 0, 0, w, h)
        }
    }

    private fun applyAlienColor(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (Color.blue(c) * 0.65f).roundToInt().coerceIn(0, 255)
            val g = (Color.red(c) * 1.25f + 25f).roundToInt().coerceIn(0, 255)
            val b = (255 - Color.green(c)).coerceIn(0, 255)
            pixels[i] = Color.argb(255, r, g, b)
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    private fun applyComicPoster(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        val dst = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val c = src[row + x]
                val lum = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
                var isEdge = false
                if (x > 0 && y > 0) {
                    val left = src[row + x - 1]
                    val up = src[row - w + x]
                    val lumL = (Color.red(left) * 299 + Color.green(left) * 587 + Color.blue(left) * 114) / 1000
                    val lumU = (Color.red(up) * 299 + Color.green(up) * 587 + Color.blue(up) * 114) / 1000
                    if (kotlin.math.abs(lum - lumL) + kotlin.math.abs(lum - lumU) > 38) {
                        isEdge = true
                    }
                }
                if (isEdge) {
                    dst[row + x] = Color.rgb(20, 20, 20)
                } else {
                    val r = ((Color.red(c) / 64) * 64 + 32).coerceIn(0, 255)
                    val g = ((Color.green(c) / 64) * 64 + 32).coerceIn(0, 255)
                    val b = ((Color.blue(c) / 64) * 64 + 32).coerceIn(0, 255)
                    dst[row + x] = Color.rgb(r, g, b)
                }
            }
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(dst, 0, w, 0, 0, w, h)
        }
    }

    private fun drawWantedFrame(source: Bitmap): Bitmap {
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val w = out.width.toFloat()
        val h = out.height.toFloat()

        // Vintage warm tint
        val tintPaint = Paint().apply { color = Color.argb(45, 196, 145, 72) }
        canvas.drawRect(0f, 0f, w, h, tintPaint)

        // Top & bottom poster bars
        val barH = h * 0.17f
        val barPaint = Paint().apply { color = Color.rgb(228, 205, 162) }
        canvas.drawRect(0f, 0f, w, barH, barPaint)
        canvas.drawRect(0f, h - barH, w, h, barPaint)

        // Outer border
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(74, 44, 20)
            style = Paint.Style.STROKE
            strokeWidth = min(w, h) * 0.025f
        }
        canvas.drawRect(
            borderPaint.strokeWidth / 2f,
            borderPaint.strokeWidth / 2f,
            w - borderPaint.strokeWidth / 2f,
            h - borderPaint.strokeWidth / 2f,
            borderPaint
        )

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(74, 44, 20)
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            textSize = barH * 0.56f
        }
        canvas.drawText("WANTED", w / 2f, barH * 0.72f, titlePaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(120, 40, 20)
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            textSize = barH * 0.34f
        }
        canvas.drawText("REWARD: ₹1,00,000", w / 2f, h - barH * 0.36f, subPaint)

        return out
    }

    private fun drawJailBars(source: Bitmap): Bitmap {
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val w = out.width.toFloat()
        val h = out.height.toFloat()

        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(42, 46, 52)
            style = Paint.Style.FILL
        }
        val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(110, 118, 128)
            style = Paint.Style.FILL
        }

        val barCount = 6
        val barWidth = w * 0.036f
        val spacing = w / (barCount + 1)

        for (i in 1..barCount) {
            val left = i * spacing - barWidth / 2f
            canvas.drawRect(left, 0f, left + barWidth, h, barPaint)
            canvas.drawRect(left + barWidth * 0.18f, 0f, left + barWidth * 0.35f, h, highlightPaint)
        }

        // Cross horizontal beams
        val crossH = h * 0.045f
        canvas.drawRect(0f, h * 0.14f, w, h * 0.14f + crossH, barPaint)
        canvas.drawRect(0f, h * 0.82f, w, h * 0.82f + crossH, barPaint)

        return out
    }

    private fun drawPartyProps(source: Bitmap): Bitmap {
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val w = out.width.toFloat()
        val h = out.height.toFloat()
        val cx = w / 2f
        val cy = h * 0.45f
        val faceW = min(w, h) * 0.56f

        // Party Hat
        val hatPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 64, 129)
            style = Paint.Style.FILL
        }
        val hatPath = Path().apply {
            moveTo(cx, cy - faceW * 1.05f)
            lineTo(cx - faceW * 0.42f, cy - faceW * 0.38f)
            lineTo(cx + faceW * 0.42f, cy - faceW * 0.38f)
            close()
        }
        canvas.drawPath(hatPath, hatPaint)

        val pomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 193, 7) }
        canvas.drawCircle(cx, cy - faceW * 1.05f, faceW * 0.09f, pomPaint)

        // Cool Sunglasses
        val glassPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(18, 18, 22)
            style = Paint.Style.FILL
        }
        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 193, 7)
            style = Paint.Style.STROKE
            strokeWidth = faceW * 0.03f
        }
        val lensW = faceW * 0.42f
        val lensH = faceW * 0.22f
        val leftLens = RectF(cx - lensW - faceW * 0.05f, cy - lensH / 2f, cx - faceW * 0.05f, cy + lensH / 2f)
        val rightLens = RectF(cx + faceW * 0.05f, cy - lensH / 2f, cx + lensW + faceW * 0.05f, cy + lensH / 2f)

        canvas.drawRoundRect(leftLens, 24f, 24f, glassPaint)
        canvas.drawRoundRect(rightLens, 24f, 24f, glassPaint)
        canvas.drawRoundRect(leftLens, 24f, 24f, framePaint)
        canvas.drawRoundRect(rightLens, 24f, 24f, framePaint)
        canvas.drawLine(leftLens.right, cy, rightLens.left, cy, framePaint)

        // Funny Mustache
        val stachePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(38, 26, 18)
            style = Paint.Style.FILL
        }
        val mY = cy + faceW * 0.34f
        val leftWing = RectF(cx - faceW * 0.34f, mY - faceW * 0.09f, cx + faceW * 0.02f, mY + faceW * 0.09f)
        val rightWing = RectF(cx - faceW * 0.02f, mY - faceW * 0.09f, cx + faceW * 0.34f, mY + faceW * 0.09f)
        canvas.drawOval(leftWing, stachePaint)
        canvas.drawOval(rightWing, stachePaint)

        return out
    }

    private fun decodeOrientedBitmap(file: File, maxDim: Int, mirrorHorizontal: Boolean): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > maxDim * 2) sample *= 2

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
        if (mirrorHorizontal) {
            matrix.postScale(-1f, 1f)
        }

        val oriented = if (!matrix.isIdentity) {
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also {
                if (it != raw) raw.recycle()
            }
        } else {
            raw
        }

        val maxSide = max(oriented.width, oriented.height)
        return if (maxSide > maxDim) {
            val scale = maxDim.toFloat() / maxSide.toFloat()
            Bitmap.createScaledBitmap(
                oriented,
                (oriented.width * scale).roundToInt().coerceAtLeast(1),
                (oriented.height * scale).roundToInt().coerceAtLeast(1),
                true
            ).also { if (it != oriented) oriented.recycle() }
        } else {
            oriented
        }
    }

    private fun saveFunnyBitmap(context: Context, bitmap: Bitmap, appSettings: AppSettings): Uri? {
        val name = "FUNNY_${SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(System.currentTimeMillis())}"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, appSettings.saveLocation.photoPath)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return try {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, appSettings.imageQuality.qualityPercent, out)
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
