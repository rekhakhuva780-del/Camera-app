package com.procam.studio.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.camera.core.ImageCapture
import androidx.camera.video.MediaStoreOutputOptions
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import com.procam.studio.settings.AppSettings
import com.procam.studio.settings.PhotoFormatOption
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

object MediaStoreUtils {

    private const val FILENAME_FORMAT = "yyyyMMdd_HHmmss_SSS"

    fun createPhotoOutputOptions(
        context: Context,
        settings: AppSettings = AppSettings()
    ): ImageCapture.OutputFileOptions {
        val name = "IMG_${SimpleDateFormat(FILENAME_FORMAT, Locale.US).format(System.currentTimeMillis())}"
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, settings.saveLocation.photoPath)
            }
        }

        val metadata = ImageCapture.Metadata().apply {
            if (settings.locationTaggingEnabled) {
                location = getLastKnownLocationIfPermitted(context)
            }
        }

        return ImageCapture.OutputFileOptions.Builder(
            context.contentResolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            contentValues
        )
            .setMetadata(metadata)
            .build()
    }

    fun saveConvertedPhotoToMediaStore(
        context: Context,
        tempJpegFile: File,
        settings: AppSettings
    ): Uri? {
        return try {
            val raw = BitmapFactory.decodeFile(tempJpegFile.absolutePath) ?: return null
            val orientation = try {
                ExifInterface(tempJpegFile.absolutePath).getAttributeInt(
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

            val name = "IMG_${SimpleDateFormat(FILENAME_FORMAT, Locale.US).format(System.currentTimeMillis())}"
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, settings.photoFormat.mimeType)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, settings.saveLocation.photoPath)
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }

            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            if (uri == null) {
                oriented.recycle()
                return null
            }

            val compressFormat = when (settings.photoFormat) {
                PhotoFormatOption.PNG -> Bitmap.CompressFormat.PNG
                PhotoFormatOption.WEBP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                PhotoFormatOption.JPEG -> Bitmap.CompressFormat.JPEG
            }

            context.contentResolver.openOutputStream(uri)?.use { out ->
                oriented.compress(compressFormat, settings.imageQuality.qualityPercent, out)
            }
            oriented.recycle()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                context.contentResolver.update(uri, done, null, null)
            }
            uri
        } catch (_: Exception) {
            null
        } finally {
            if (tempJpegFile.exists()) tempJpegFile.delete()
        }
    }

    fun createVideoOutputOptions(
        context: Context,
        settings: AppSettings = AppSettings()
    ): MediaStoreOutputOptions {
        val name = "VID_${SimpleDateFormat(FILENAME_FORMAT, Locale.US).format(System.currentTimeMillis())}"
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, settings.saveLocation.videoPath)
            }
        }

        return MediaStoreOutputOptions.Builder(
            context.contentResolver,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        )
            .setContentValues(contentValues)
            .build()
    }

    @SuppressLint("MissingPermission")
    private fun getLastKnownLocationIfPermitted(context: Context): Location? {
        val hasFine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return null

        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val providers = lm.getProviders(true)
            var best: Location? = null
            for (provider in providers) {
                val loc = lm.getLastKnownLocation(provider) ?: continue
                if (best == null || loc.accuracy < best.accuracy) {
                    best = loc
                }
            }
            best
        } catch (_: Exception) {
            null
        }
    }
}
