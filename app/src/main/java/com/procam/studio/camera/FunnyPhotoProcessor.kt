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
import kotlin.math.abs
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
    BIG_EYES("Big Eyes", true),
    SWIRL("Swirl", true),
    WAVE("Wave", true),
    GLITCH("Glitch", true),
    PIXEL_8BIT("8-Bit", true),
    MIRROR("Mirror", false),
    ALIEN("Alien", false),
    COMIC("Comic", false),
    THUG_LIFE("Thug Life", false),
    BREAKING_NEWS("News", false),
    MEME("Meme", false),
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
        appSettings: AppSettings,
        memeTopText: String = "WHEN CAMERA OPENS...",
        memeBottomText: String = "ME LOOKING LIKE THIS"
    ): Uri? {
        return try {
            val source = decodeOrientedBitmap(tempPhotoFile, maxDim = 1800, mirrorHorizontal = isFrontCamera)
                ?: return null
            val processed = applyEffect(
                source = source,
                effect = effect,
                intensity = intensity.coerceIn(0.25f, 1f),
                memeTopText = memeTopText,
                memeBottomText = memeBottomText
            )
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

    private fun applyEffect(
        source: Bitmap,
        effect: FunnyEffect,
        intensity: Float,
        memeTopText: String,
        memeBottomText: String
    ): Bitmap {
        return when (effect) {
            FunnyEffect.BULGE -> applyRadialWarp(source, isBulge = true, strength = intensity)
            FunnyEffect.PINCH -> applyRadialWarp(source, isBulge = false, strength = intensity)
            FunnyEffect.BIG_EYES -> applyBigEyes(source, strength = intensity)
            FunnyEffect.SWIRL -> applySwirl(source, strength = intensity)
            FunnyEffect.WAVE -> applyWave(source, strength = intensity)
            FunnyEffect.GLITCH -> applyRgbGlitch(source, strength = intensity)
            FunnyEffect.PIXEL_8BIT -> applyPixelate(source, strength = intensity)
            FunnyEffect.MIRROR -> applyMirrorSplit(source)
            FunnyEffect.ALIEN -> applyAlienColor(source)
            FunnyEffect.COMIC -> applyComicPoster(source)
            FunnyEffect.THUG_LIFE -> drawThugLife(source)
            FunnyEffect.BREAKING_NEWS -> drawBreakingNews(source)
            FunnyEffect.MEME -> drawMemeTemplate(source, memeTopText, memeBottomText)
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

    private fun applyBigEyes(source: Bitmap, strength: Float): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        val dst = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)

        val eyeY = h * 0.44f
        val leftEyeX = w * 0.36f
        val rightEyeX = w * 0.64f
        val radius = min(w, h) * 0.16f
        val power = 1f + strength * 1.25f

        for (y in 0 until h) {
            val row = y * w
            val dy = y - eyeY
            for (x in 0 until w) {
                val dxL = x - leftEyeX
                val dxR = x - rightEyeX
                val distL = hypot(dxL.toDouble(), dy.toDouble()).toFloat()
                val distR = hypot(dxR.toDouble(), dy.toDouble()).toFloat()

                when {
                    distL < radius && distL > 0.001f -> {
                        val norm = distL / radius
                        val ratio = norm.toDouble().pow(power.toDouble()).toFloat() / norm
                        val sx = (leftEyeX + dxL * ratio).roundToInt().coerceIn(0, w - 1)
                        val sy = (eyeY + dy * ratio).roundToInt().coerceIn(0, h - 1)
                        dst[row + x] = src[sy * w + sx]
                    }
                    distR < radius && distR > 0.001f -> {
                        val norm = distR / radius
                        val ratio = norm.toDouble().pow(power.toDouble()).toFloat() / norm
                        val sx = (rightEyeX + dxR * ratio).roundToInt().coerceIn(0, w - 1)
                        val sy = (eyeY + dy * ratio).roundToInt().coerceIn(0, h - 1)
                        dst[row + x] = src[sy * w + sx]
                    }
                    else -> dst[row + x] = src[row + x]
                }
            }
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(dst, 0, w, 0, 0, w, h)
        }
    }

    private fun applyRgbGlitch(source: Bitmap, strength: Float): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        val dst = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)

        val maxShift = (w * 0.028f * strength).roundToInt().coerceAtLeast(4)
        for (y in 0 until h) {
            val row = y * w
            val bandShift = if ((y / 28) % 5 == 0) (maxShift * 1.6f).roundToInt() else 0
            val scanDark = if (y % 4 == 0) 0.88f else 1f
            for (x in 0 until w) {
                val rx = (x + maxShift + bandShift).coerceIn(0, w - 1)
                val gx = (x + bandShift / 2).coerceIn(0, w - 1)
                val bx = (x - maxShift + bandShift).coerceIn(0, w - 1)

                val r = (Color.red(src[row + rx]) * scanDark).roundToInt().coerceIn(0, 255)
                val g = (Color.green(src[row + gx]) * scanDark).roundToInt().coerceIn(0, 255)
                val b = (Color.blue(src[row + bx]) * scanDark).roundToInt().coerceIn(0, 255)
                dst[row + x] = Color.rgb(r, g, b)
            }
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(dst, 0, w, 0, 0, w, h)
        }
    }

    private fun applyPixelate(source: Bitmap, strength: Float): Bitmap {
        val w = source.width
        val h = source.height
        val blockSize = ((min(w, h) * 0.032f) * strength).roundToInt().coerceIn(8, 56)
        val smallW = (w / blockSize).coerceAtLeast(16)
        val smallH = (h / blockSize).coerceAtLeast(16)

        val tiny = Bitmap.createScaledBitmap(source, smallW, smallH, false)
        val pixelated = Bitmap.createScaledBitmap(tiny, w, h, false)
        tiny.recycle()
        return pixelated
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
                    if (abs(lum - lumL) + abs(lum - lumU) > 38) {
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

    private fun drawThugLife(source: Bitmap): Bitmap {
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val w = out.width.toFloat()
        val h = out.height.toFloat()
        val cx = w / 2f
        val cy = h * 0.44f
        val unit = min(w, h) * 0.042f

        val blackPaint = Paint().apply { color = Color.BLACK }
        val whitePaint = Paint().apply { color = Color.WHITE }

        val startX = cx - unit * 7f
        val startY = cy - unit * 1.5f
        canvas.drawRect(startX, startY, startX + unit * 14f, startY + unit, blackPaint)
        canvas.drawRect(startX + unit, startY + unit, startX + unit * 6f, startY + unit * 3f, blackPaint)
        canvas.drawRect(startX + unit * 8f, startY + unit, startX + unit * 13f, startY + unit * 3f, blackPaint)
        canvas.drawRect(startX + unit * 2f, startY + unit * 3f, startX + unit * 5f, startY + unit * 4f, blackPaint)
        canvas.drawRect(startX + unit * 9f, startY + unit * 3f, startX + unit * 12f, startY + unit * 4f, blackPaint)
        canvas.drawRect(startX + unit * 2f, startY + unit, startX + unit * 3f, startY + unit * 2f, whitePaint)
        canvas.drawRect(startX + unit * 3f, startY + unit * 2f, startX + unit * 4f, startY + unit * 3f, whitePaint)
        canvas.drawRect(startX + unit * 9f, startY + unit, startX + unit * 10f, startY + unit * 2f, whitePaint)
        canvas.drawRect(startX + unit * 10f, startY + unit * 2f, startX + unit * 11f, startY + unit * 3f, whitePaint)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            textSize = min(w, h) * 0.11f
            style = Paint.Style.STROKE
            strokeWidth = min(w, h) * 0.018f
        }
        val fillPaint = Paint(strokePaint).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        canvas.drawText("THUG LIFE", cx, h * 0.88f, strokePaint)
        canvas.drawText("THUG LIFE", cx, h * 0.88f, fillPaint)
        return out
    }

    private fun drawBreakingNews(source: Bitmap): Bitmap {
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val w = out.width.toFloat()
        val h = out.height.toFloat()

        val liveRect = RectF(w * 0.05f, h * 0.05f, w * 0.28f, h * 0.11f)
        canvas.drawRoundRect(liveRect, 14f, 14f, Paint().apply { color = Color.rgb(220, 24, 24) })
        val liveText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
            textSize = liveRect.height() * 0.58f
        }
        canvas.drawText("● LIVE", liveRect.centerX(), liveRect.centerY() + liveText.textSize * 0.35f, liveText)

        val bannerTop = h * 0.77f
        val bannerH = h * 0.08f
        canvas.drawRect(0f, bannerTop, w, bannerTop + bannerH, Paint().apply { color = Color.rgb(210, 18, 18) })
        canvas.drawRect(0f, bannerTop + bannerH, w, bannerTop + bannerH * 2.1f, Paint().apply { color = Color.argb(235, 245, 245, 245) })

        val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.DEFAULT_BOLD
            textSize = bannerH * 0.58f
        }
        canvas.drawText("BREAKING NEWS", w * 0.05f, bannerTop + bannerH * 0.72f, headPaint)

        val tickerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(20, 20, 24)
            typeface = Typeface.DEFAULT_BOLD
            textSize = bannerH * 0.46f
        }
        canvas.drawText("LEGEND SPOTTED ON CAMERA!", w * 0.05f, bannerTop + bannerH * 1.7f, tickerPaint)
        return out
    }

    private fun drawMemeTemplate(source: Bitmap, topTextRaw: String, bottomTextRaw: String): Bitmap {
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val w = out.width.toFloat()
        val h = out.height.toFloat()

        fun drawAutoFitMemeLine(text: String, yPos: Float) {
            val cleaned = text.trim()
            if (cleaned.isEmpty()) return
            var size = min(w, h) * 0.092f
            val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textSize = size
                style = Paint.Style.STROKE
            }
            // Auto-shrink font if text is long so Hindi/English lines never clip
            val maxTextWidth = w * 0.9f
            while (outline.measureText(cleaned) > maxTextWidth && size > min(w, h) * 0.036f) {
                size *= 0.92f
                outline.textSize = size
            }
            outline.strokeWidth = size * 0.16f

            val fill = Paint(outline).apply {
                color = Color.WHITE
                style = Paint.Style.FILL
            }
            canvas.drawText(cleaned, w / 2f, yPos, outline)
            canvas.drawText(cleaned, w / 2f, yPos, fill)
        }

        drawAutoFitMemeLine(topTextRaw, h * 0.13f)
        drawAutoFitMemeLine(bottomTextRaw, h * 0.91f)
        return out
    }

    private fun drawWantedFrame(source: Bitmap): Bitmap {
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val w = out.width.toFloat()
        val h = out.height.toFloat()

        canvas.drawRect(0f, 0f, w, h, Paint().apply { color = Color.argb(45, 196, 145, 72) })
        val barH = h * 0.17f
        val barPaint = Paint().apply { color = Color.rgb(228, 205, 162) }
        canvas.drawRect(0f, 0f, w, barH, barPaint)
        canvas.drawRect(0f, h - barH, w, h, barPaint)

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

        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(42, 46, 52) }
        val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(110, 118, 128) }
        val barCount = 6
        val barWidth = w * 0.036f
        val spacing = w / (barCount + 1)

        for (i in 1..barCount) {
            val left = i * spacing - barWidth / 2f
            canvas.drawRect(left, 0f, left + barWidth, h, barPaint)
            canvas.drawRect(left + barWidth * 0.18f, 0f, left + barWidth * 0.35f, h, highlightPaint)
        }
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

        val hatPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 64, 129) }
        val hatPath = Path().apply {
            moveTo(cx, cy - faceW * 1.05f)
            lineTo(cx - faceW * 0.42f, cy - faceW * 0.38f)
            lineTo(cx + faceW * 0.42f, cy - faceW * 0.38f)
            close()
        }
        canvas.drawPath(hatPath, hatPaint)
        canvas.drawCircle(cx, cy - faceW * 1.05f, faceW * 0.09f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 193, 7) })

        val glassPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(18, 18, 22) }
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

        val stachePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(38, 26, 18) }
        val mY = cy + faceW * 0.34f
        canvas.drawOval(RectF(cx - faceW * 0.34f, mY - faceW * 0.09f, cx + faceW * 0.02f, mY + faceW * 0.09f), stachePaint)
        canvas.drawOval(RectF(cx - faceW * 0.02f, mY - faceW * 0.09f, cx + faceW * 0.34f, mY + faceW * 0.09f), stachePaint)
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
        if (mirrorHorizontal) matrix.postScale(-1f, 1f)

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
