package com.procam.studio.scanner

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import androidx.exifinterface.media.ExifInterface
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object DocumentImageProcessor {

    fun loadOrientedBitmap(filePath: String, maxDimension: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(filePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            val longest = max(bounds.outWidth, bounds.outHeight)
            while (longest / sample > maxDimension * 2) sample *= 2

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = BitmapFactory.decodeFile(filePath, opts) ?: return null

            val orientation = try {
                ExifInterface(filePath).getAttributeInt(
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

            val maxSide = max(oriented.width, oriented.height)
            if (maxSide > maxDimension) {
                val scale = maxDimension.toFloat() / maxSide.toFloat()
                val tw = (oriented.width * scale).roundToInt().coerceAtLeast(1)
                val th = (oriented.height * scale).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(oriented, tw, th, true).also {
                    if (it != oriented) oriented.recycle()
                }
            } else {
                oriented
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Automatically detects the 4 corners of a paper document against a background.
     * Uses luminance + low-saturation paper score + edge gradients to locate the 4 extremal corners.
     */
    fun detectDocumentQuad(source: Bitmap): DocQuad {
        val targetW = 160
        val scale = targetW.toFloat() / source.width.coerceAtLeast(1)
        val targetH = (source.height * scale).roundToInt().coerceIn(80, 280)
        val small = Bitmap.createScaledBitmap(source, targetW, targetH, true)

        val pixels = IntArray(targetW * targetH)
        small.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
        if (small != source) small.recycle()

        // Measure average border luminance to distinguish document paper from background
        var borderLumSum = 0L
        var borderCount = 0
        for (x in 0 until targetW) {
            borderLumSum += luminance(pixels[x])
            borderLumSum += luminance(pixels[(targetH - 1) * targetW + x])
            borderCount += 2
        }
        for (y in 0 until targetH) {
            borderLumSum += luminance(pixels[y * targetW])
            borderLumSum += luminance(pixels[y * targetW + targetW - 1])
            borderCount += 2
        }
        val borderAvg = (borderLumSum / borderCount.coerceAtLeast(1)).toInt()

        // Measure center region luminance
        var centerLumSum = 0L
        var centerCount = 0
        for (y in targetH / 3 until (targetH * 2) / 3) {
            for (x in targetW / 3 until (targetW * 2) / 3) {
                centerLumSum += luminance(pixels[y * targetW + x])
                centerCount++
            }
        }
        val centerAvg = (centerLumSum / centerCount.coerceAtLeast(1)).toInt()

        // If center is brighter than border, detect paper pixels; otherwise detect high-gradient edges
        val paperIsBrighter = centerAvg > borderAvg + 14
        val threshold = ((borderAvg + centerAvg) / 2).coerceIn(75, 210)

        var tlBest = Int.MAX_VALUE
        var trBest = Int.MIN_VALUE
        var brBest = Int.MIN_VALUE
        var blBest = Int.MIN_VALUE

        var tlX = (targetW * 0.08f).toInt(); var tlY = (targetH * 0.08f).toInt()
        var trX = (targetW * 0.92f).toInt(); var trY = (targetH * 0.08f).toInt()
        var brX = (targetW * 0.92f).toInt(); var brY = (targetH * 0.92f).toInt()
        var blX = (targetW * 0.08f).toInt(); var blY = (targetH * 0.92f).toInt()

        var matchedCount = 0
        val marginX = (targetW * 0.03f).toInt()
        val marginY = (targetH * 0.03f).toInt()

        for (y in marginY until targetH - marginY) {
            val row = y * targetW
            for (x in marginX until targetW - marginX) {
                val c = pixels[row + x]
                val lum = luminance(c)
                val isDocPixel = if (paperIsBrighter) {
                    lum >= threshold
                } else {
                    val leftLum = luminance(pixels[row + x - 1])
                    val upLum = luminance(pixels[row - targetW + x])
                    (abs(lum - leftLum) + abs(lum - upLum)) > 48
                }

                if (isDocPixel) {
                    matchedCount++
                    val sum = x + y
                    val diff = x - y
                    if (sum < tlBest) { tlBest = sum; tlX = x; tlY = y }
                    if (diff > trBest) { trBest = diff; trX = x; trY = y }
                    if (sum > brBest) { brBest = sum; brX = x; brY = y }
                    if (-diff > blBest) { blBest = -diff; blX = x; blY = y }
                }
            }
        }

        // Validate quad area (must cover at least 15% of frame, otherwise return balanced default)
        val quadW = ((trX - tlX) + (brX - blX)) / 2f
        val quadH = ((blY - tlY) + (brY - trY)) / 2f
        val areaFrac = (quadW * quadH) / (targetW * targetH).toFloat()

        return if (matchedCount < 80 || areaFrac < 0.15f) {
            DocQuad(
                topLeft = NormPoint(0.08f, 0.08f),
                topRight = NormPoint(0.92f, 0.08f),
                bottomRight = NormPoint(0.92f, 0.92f),
                bottomLeft = NormPoint(0.08f, 0.92f)
            )
        } else {
            DocQuad(
                topLeft = NormPoint((tlX.toFloat() / targetW).coerceIn(0.01f, 0.45f), (tlY.toFloat() / targetH).coerceIn(0.01f, 0.45f)),
                topRight = NormPoint((trX.toFloat() / targetW).coerceIn(0.55f, 0.99f), (trY.toFloat() / targetH).coerceIn(0.01f, 0.45f)),
                bottomRight = NormPoint((brX.toFloat() / targetW).coerceIn(0.55f, 0.99f), (brY.toFloat() / targetH).coerceIn(0.55f, 0.99f)),
                bottomLeft = NormPoint((blX.toFloat() / targetW).coerceIn(0.01f, 0.45f), (blY.toFloat() / targetH).coerceIn(0.55f, 0.99f))
            )
        }
    }

    /**
     * Full document processing pipeline: Perspective Correction -> Rotation -> Enhancement Mode -> Manual Sliders.
     */
    fun processPage(source: Bitmap, state: DocPageEditState, applyPerspective: Boolean): Bitmap {
        var working = if (applyPerspective && !state.quad.isFullFrame()) {
            warpPerspective(source, state.quad)
        } else {
            source.copy(Bitmap.Config.ARGB_8888, true)
        }

        // Apply rotation
        val rot = ((state.rotationDegrees % 360) + 360) % 360
        if (rot != 0) {
            val matrix = Matrix().apply { postRotate(rot.toFloat()) }
            val rotated = Bitmap.createBitmap(working, 0, 0, working.width, working.height, matrix, true)
            working.recycle()
            working = rotated
        }

        // Apply selected enhancement mode
        when (state.enhanceMode) {
            DocEnhanceMode.ORIGINAL_COLOR -> Unit
            DocEnhanceMode.AUTO_ENHANCE -> {
                applyIlluminationClean(working, shadowStrength = 0.45f, whitenStrength = 0.35f, boostColor = 1.12f)
            }
            DocEnhanceMode.BLACK_AND_WHITE -> {
                applyAdaptiveBlackAndWhite(working)
            }
            DocEnhanceMode.GRAYSCALE -> {
                applyHighContrastGrayscale(working)
            }
            DocEnhanceMode.MAGIC_COLOR -> {
                applyIlluminationClean(working, shadowStrength = 0.78f, whitenStrength = 0.65f, boostColor = 1.32f)
            }
            DocEnhanceMode.TEXT_ENHANCE -> {
                applyIlluminationClean(working, shadowStrength = 0.85f, whitenStrength = 0.8f, boostColor = 1.15f)
                val sharp = applyUnsharpMask(working, 0.75f)
                working.recycle()
                working = sharp
            }
        }

        // Apply user-controlled Shadow Removal & Paper Whitening
        if (state.shadowRemoval > 1f || state.backgroundWhiten > 1f) {
            applyIlluminationClean(
                working,
                shadowStrength = state.shadowRemoval / 100f,
                whitenStrength = state.backgroundWhiten / 100f,
                boostColor = 1.05f
            )
        }

        // Apply Brightness & Contrast
        if (abs(state.brightness) > 0.5f || abs(state.contrast) > 0.5f) {
            val adjusted = applyBrightnessContrast(working, state.brightness, state.contrast)
            working.recycle()
            working = adjusted
        }

        // Apply Sharpness
        if (state.sharpness > 0.5f) {
            val sharpened = applyUnsharpMask(working, state.sharpness / 100f)
            working.recycle()
            working = sharpened
        }

        return working
    }

    /**
     * Real 4-corner Homography Perspective Correction with bilinear interpolation.
     */
    fun warpPerspective(source: Bitmap, quad: DocQuad): Bitmap {
        val sw = source.width
        val sh = source.height

        val x0 = quad.topLeft.x * sw; val y0 = quad.topLeft.y * sh
        val x1 = quad.topRight.x * sw; val y1 = quad.topRight.y * sh
        val x2 = quad.bottomRight.x * sw; val y2 = quad.bottomRight.y * sh
        val x3 = quad.bottomLeft.x * sw; val y3 = quad.bottomLeft.y * sh

        val topW = hypot((x1 - x0).toDouble(), (y1 - y0).toDouble())
        val botW = hypot((x2 - x3).toDouble(), (y2 - y3).toDouble())
        val leftH = hypot((x3 - x0).toDouble(), (y3 - y0).toDouble())
        val rightH = hypot((x2 - x1).toDouble(), (y2 - y1).toDouble())

        val dstW = max(topW, botW).roundToInt().coerceIn(64, 2400)
        val dstH = max(leftH, rightH).roundToInt().coerceIn(64, 3200)

        // Compute homography mapping destination rectangle -> source quadrilateral
        val h = solveHomography(
            dstPts = doubleArrayOf(0.0, 0.0, dstW.toDouble(), 0.0, dstW.toDouble(), dstH.toDouble(), 0.0, dstH.toDouble()),
            srcPts = doubleArrayOf(x0.toDouble(), y0.toDouble(), x1.toDouble(), y1.toDouble(), x2.toDouble(), y2.toDouble(), x3.toDouble(), y3.toDouble())
        ) ?: return source.copy(Bitmap.Config.ARGB_8888, true)

        val srcPixels = IntArray(sw * sh)
        source.getPixels(srcPixels, 0, sw, 0, 0, sw, sh)
        val dstPixels = IntArray(dstW * dstH)

        val h0 = h[0]; val h1 = h[1]; val h2 = h[2]
        val h3 = h[3]; val h4 = h[4]; val h5 = h[5]
        val h6 = h[6]; val h7 = h[7]

        for (y in 0 until dstH) {
            val rowOffset = y * dstW
            val hy1 = h1 * y + h2
            val hy4 = h4 * y + h5
            val hy7 = h7 * y + 1.0

            for (x in 0 until dstW) {
                val denom = h6 * x + hy7
                if (abs(denom) < 1e-8) continue
                val sx = (h0 * x + hy1) / denom
                val sy = (h3 * x + hy4) / denom

                val ix = sx.toInt()
                val iy = sy.toInt()
                if (ix < 0 || iy < 0 || ix >= sw - 1 || iy >= sh - 1) {
                    val cx = ix.coerceIn(0, sw - 1)
                    val cy = iy.coerceIn(0, sh - 1)
                    dstPixels[rowOffset + x] = srcPixels[cy * sw + cx]
                } else {
                    val fx = (sx - ix).toFloat()
                    val fy = (sy - iy).toFloat()
                    val ifx = 1f - fx
                    val ify = 1f - fy

                    val idx = iy * sw + ix
                    val c00 = srcPixels[idx]
                    val c10 = srcPixels[idx + 1]
                    val c01 = srcPixels[idx + sw]
                    val c11 = srcPixels[idx + sw + 1]

                    val w00 = ifx * ify
                    val w10 = fx * ify
                    val w01 = ifx * fy
                    val w11 = fx * fy

                    val r = (Color.red(c00) * w00 + Color.red(c10) * w10 + Color.red(c01) * w01 + Color.red(c11) * w11).toInt()
                    val g = (Color.green(c00) * w00 + Color.green(c10) * w10 + Color.green(c01) * w01 + Color.green(c11) * w11).toInt()
                    val b = (Color.blue(c00) * w00 + Color.blue(c10) * w10 + Color.blue(c01) * w01 + Color.blue(c11) * w11).toInt()
                    dstPixels[rowOffset + x] = Color.argb(255, r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
                }
            }
        }

        return Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888).apply {
            setPixels(dstPixels, 0, dstW, 0, 0, dstW, dstH)
        }
    }

    private fun solveHomography(dstPts: DoubleArray, srcPts: DoubleArray): DoubleArray? {
        val a = Array(8) { DoubleArray(9) }
        for (i in 0 until 4) {
            val dx = dstPts[i * 2]
            val dy = dstPts[i * 2 + 1]
            val sx = srcPts[i * 2]
            val sy = srcPts[i * 2 + 1]

            val r1 = i * 2
            a[r1][0] = dx; a[r1][1] = dy; a[r1][2] = 1.0
            a[r1][3] = 0.0; a[r1][4] = 0.0; a[r1][5] = 0.0
            a[r1][6] = -dx * sx; a[r1][7] = -dy * sx; a[r1][8] = sx

            val r2 = r1 + 1
            a[r2][0] = 0.0; a[r2][1] = 0.0; a[r2][2] = 0.0
            a[r2][3] = dx; a[r2][4] = dy; a[r2][5] = 1.0
            a[r2][6] = -dx * sy; a[r2][7] = -dy * sy; a[r2][8] = sy
        }

        // Gaussian elimination with partial pivoting
        for (col in 0 until 8) {
            var pivot = col
            for (row in col + 1 until 8) {
                if (abs(a[row][col]) > abs(a[pivot][col])) pivot = row
            }
            if (abs(a[pivot][col]) < 1e-10) return null
            val tmp = a[col]; a[col] = a[pivot]; a[pivot] = tmp

            val div = a[col][col]
            for (j in col..8) a[col][j] /= div

            for (row in 0 until 8) {
                if (row == col) continue
                val factor = a[row][col]
                for (j in col..8) a[row][j] -= factor * a[col][j]
            }
        }

        return DoubleArray(8) { a[it][8] }
    }

    /**
     * Illumination-division shadow removal & saturation-protected paper whitening.
     * Removes dark shadows without washing out colored stamps, ink, or faint text.
     */
    private fun applyIlluminationClean(
        bitmap: Bitmap,
        shadowStrength: Float,
        whitenStrength: Float,
        boostColor: Float
    ) {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        // Downscale & upscale to estimate smooth background illumination map
        val bgW = (w / 24).coerceIn(16, 80)
        val bgH = (h / 24).coerceIn(16, 80)
        val tiny = Bitmap.createScaledBitmap(bitmap, bgW, bgH, true)
        val bgMap = Bitmap.createScaledBitmap(tiny, w, h, true)
        tiny.recycle()

        val bgPixels = IntArray(w * h)
        bgMap.getPixels(bgPixels, 0, w, 0, 0, w, h)
        bgMap.recycle()

        val sWeight = shadowStrength.coerceIn(0f, 1f)
        val wWeight = whitenStrength.coerceIn(0f, 1f)

        for (i in pixels.indices) {
            val c = pixels[i]
            val r = Color.red(c)
            val g = Color.green(c)
            val b = Color.blue(c)

            val bgC = bgPixels[i]
            val bgR = Color.red(bgC).coerceAtLeast(35)
            val bgG = Color.green(bgC).coerceAtLeast(35)
            val bgB = Color.blue(bgC).coerceAtLeast(35)

            // Divide pixel by local illumination to remove uneven shadows
            val normR = ((r * 255f) / bgR).coerceIn(0f, 255f)
            val normG = ((g * 255f) / bgG).coerceIn(0f, 255f)
            val normB = ((b * 255f) / bgB).coerceIn(0f, 255f)

            var outR = r + (normR - r) * sWeight
            var outG = g + (normG - g) * sWeight
            var outB = b + (normB - b) * sWeight

            // Protect colorful ink/stamps from paper whitening using chroma check
            val maxC = max(outR, max(outG, outB))
            val minC = min(outR, min(outG, outB))
            val chroma = maxC - minC
            val lum = 0.299f * outR + 0.587f * outG + 0.114f * outB

            if (wWeight > 0f && lum > 175f && chroma < 32f) {
                val paperFactor = ((lum - 175f) / 80f).coerceIn(0f, 1f) * wWeight
                outR += (255f - outR) * paperFactor
                outG += (255f - outG) * paperFactor
                outB += (255f - outB) * paperFactor
            } else if (boostColor > 1.01f) {
                // Slightly deepen ink / boost saturation on text & colored elements
                val avg = (outR + outG + outB) / 3f
                outR = avg + (outR - avg) * boostColor
                outG = avg + (outG - avg) * boostColor
                outB = avg + (outB - avg) * boostColor
            }

            pixels[i] = Color.argb(
                255,
                outR.roundToInt().coerceIn(0, 255),
                outG.roundToInt().coerceIn(0, 255),
                outB.roundToInt().coerceIn(0, 255)
            )
        }

        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    /**
     * Local adaptive thresholding using integral image — produces crisp shadow-free B&W documents.
     */
    private fun applyAdaptiveBlackAndWhite(bitmap: Bitmap) {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        val gray = IntArray(w * h)
        val integral = LongArray((w + 1) * (h + 1))

        for (y in 0 until h) {
            var rowSum = 0L
            val rowOff = y * w
            val intRow = (y + 1) * (w + 1)
            val prevIntRow = y * (w + 1)
            for (x in 0 until w) {
                val lum = luminance(pixels[rowOff + x])
                gray[rowOff + x] = lum
                rowSum += lum
                integral[intRow + x + 1] = integral[prevIntRow + x + 1] + rowSum
            }
        }

        val radius = (min(w, h) / 28).coerceIn(8, 28)
        for (y in 0 until h) {
            val y1 = (y - radius).coerceAtLeast(0)
            val y2 = (y + radius).coerceAtMost(h - 1)
            val rowOff = y * w
            for (x in 0 until w) {
                val x1 = (x - radius).coerceAtLeast(0)
                val x2 = (x + radius).coerceAtMost(w - 1)
                val count = (x2 - x1 + 1) * (y2 - y1 + 1)
                val sum = integral[(y2 + 1) * (w + 1) + (x2 + 1)] -
                    integral[y1 * (w + 1) + (x2 + 1)] -
                    integral[(y2 + 1) * (w + 1) + x1] +
                    integral[y1 * (w + 1) + x1]
                val localMean = (sum / count.coerceAtLeast(1)).toInt()
                val v = if (gray[rowOff + x] < localMean - 14) 0 else 255
                pixels[rowOff + x] = Color.argb(255, v, v, v)
            }
        }

        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun applyHighContrastGrayscale(bitmap: Bitmap) {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        for (i in pixels.indices) {
            val lum = luminance(pixels[i])
            val stretched = (((lum - 24f) / 206f) * 255f).roundToInt().coerceIn(0, 255)
            pixels[i] = Color.argb(255, stretched, stretched, stretched)
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun applyBrightnessContrast(source: Bitmap, brightness: Float, contrast: Float): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cm = ColorMatrix()

        val scale = 1f + (contrast / 100f) * 0.75f
        val translate = (-0.5f * scale + 0.5f) * 255f + brightness * 1.15f
        cm.set(
            floatArrayOf(
                scale, 0f, 0f, 0f, translate,
                0f, scale, 0f, 0f, translate,
                0f, 0f, scale, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.colorFilter = ColorMatrixColorFilter(cm)
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    private fun applyUnsharpMask(source: Bitmap, amount: Float): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        val dst = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        System.arraycopy(src, 0, dst, 0, src.size)

        val strength = amount * 1.35f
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
                dst[idx] = Color.argb(255, r, g, b)
            }
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(dst, 0, w, 0, 0, w, h)
        }
    }

    private fun luminance(color: Int): Int {
        return (Color.red(color) * 299 + Color.green(color) * 587 + Color.blue(color) * 114) / 1000
    }
}
