package com.procam.studio.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Locale

object TimeLapseEncoder {

    fun encodeFramesToMediaStore(
        context: Context,
        frameFiles: List<File>,
        outputFps: Int = 24
    ): Uri? {
        if (frameFiles.size < 2) return null

        val firstBitmap = decodeOrientedFrame(frameFiles.first(), 1280) ?: return null
        val isPortrait = firstBitmap.height > firstBitmap.width
        val videoWidth = if (isPortrait) 720 else 1280
        val videoHeight = if (isPortrait) 1280 else 720
        firstBitmap.recycle()

        val tempMp4 = File(context.cacheDir, "timelapse_${System.currentTimeMillis()}.mp4")
        var codecRef: MediaCodec? = null
        var muxerRef: MediaMuxer? = null
        var muxerStarted = false

        try {
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, videoWidth, videoHeight).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, 6_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, outputFps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            val activeCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codecRef = activeCodec
            activeCodec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val inputSurface = activeCodec.createInputSurface()
            activeCodec.start()

            val activeMuxer = MediaMuxer(tempMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxerRef = activeMuxer
            val bufferInfo = MediaCodec.BufferInfo()
            var trackIndex = -1
            var muxedFrameIndex = 0L
            val frameDurationUs = 1_000_000L / outputFps.coerceAtLeast(1)

            fun drainEncoder(endOfStream: Boolean) {
                if (endOfStream) {
                    activeCodec.signalEndOfInputStream()
                }
                while (true) {
                    val outIndex = activeCodec.dequeueOutputBuffer(bufferInfo, 10_000L)
                    when {
                        outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                        }
                        outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                trackIndex = activeMuxer.addTrack(activeCodec.outputFormat)
                                activeMuxer.start()
                                muxerStarted = true
                            }
                        }
                        outIndex >= 0 -> {
                            val encodedData = activeCodec.getOutputBuffer(outIndex)
                            if (encodedData != null && bufferInfo.size > 0 && muxerStarted) {
                                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                    encodedData.position(bufferInfo.offset)
                                    encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                    bufferInfo.presentationTimeUs = muxedFrameIndex * frameDurationUs
                                    activeMuxer.writeSampleData(trackIndex, encodedData, bufferInfo)
                                    muxedFrameIndex++
                                }
                            }
                            activeCodec.releaseOutputBuffer(outIndex, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                break
                            }
                        }
                    }
                }
            }

            for (file in frameFiles) {
                val bmp = decodeOrientedFrame(file, 1280) ?: continue
                val canvas = inputSurface.lockCanvas(null)
                try {
                    canvas.drawColor(android.graphics.Color.BLACK)
                    val dstRect = calculateCenterCropRect(bmp.width, bmp.height, videoWidth, videoHeight)
                    canvas.drawBitmap(bmp, null, dstRect, null)
                } finally {
                    inputSurface.unlockCanvasAndPost(canvas)
                    bmp.recycle()
                }
                drainEncoder(endOfStream = false)
            }

            drainEncoder(endOfStream = true)
            inputSurface.release()

            activeCodec.stop()
            activeCodec.release()
            codecRef = null

            if (muxerStarted) {
                activeMuxer.stop()
            }
            activeMuxer.release()
            muxerRef = null

            if (!tempMp4.exists() || tempMp4.length() == 0L) return null
            return copyMp4ToMediaStore(context, tempMp4)
        } catch (_: Exception) {
            return null
        } finally {
            try { codecRef?.release() } catch (_: Exception) {}
            try { muxerRef?.release() } catch (_: Exception) {}
            if (tempMp4.exists()) tempMp4.delete()
        }
    }

    private fun decodeOrientedFrame(file: File, maxDim: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxSide / sample > maxDim * 2) sample *= 2

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null

            val exifOrientation = try {
                ExifInterface(file.absolutePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } catch (_: Exception) {
                ExifInterface.ORIENTATION_NORMAL
            }

            val matrix = Matrix()
            when (exifOrientation) {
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

    private fun calculateCenterCropRect(srcW: Int, srcH: Int, dstW: Int, dstH: Int): Rect {
        val scale = maxOf(dstW.toFloat() / srcW, dstH.toFloat() / srcH)
        val scaledW = (srcW * scale).toInt()
        val scaledH = (srcH * scale).toInt()
        val left = (dstW - scaledW) / 2
        val top = (dstH - scaledH) / 2
        return Rect(left, top, left + scaledW, top + scaledH)
    }

    private fun copyMp4ToMediaStore(context: Context, mp4File: File): Uri? {
        val name = "TLAPSE_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())}"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/ProCamStudio")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return try {
            FileInputStream(mp4File).use { input ->
                context.contentResolver.openOutputStream(uri)?.use { output ->
                    input.copyTo(output)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                context.contentResolver.update(uri, done, null, null)
            }
            uri
        } catch (_: Exception) {
            context.contentResolver.delete(uri, null, null)
            null
        }
    }
}
