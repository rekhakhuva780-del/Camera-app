package com.procam.studio.gallery

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Size
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream

sealed class MediaMutationResult {
    data object Success : MediaMutationResult()
    data class NeedsPermission(val intentSender: IntentSender) : MediaMutationResult()
    data class Error(val message: String) : MediaMutationResult()
}

object GalleryRepository {

    fun loadAllMedia(context: Context): List<GalleryMediaItem> {
        val items = mutableListOf<GalleryMediaItem>()
        items.addAll(queryImages(context))
        items.addAll(queryVideos(context))
        return items.sortedByDescending { it.dateAddedSec }
    }

    private fun queryImages(context: Context): List<GalleryMediaItem> {
        val result = mutableListOf<GalleryMediaItem>()
        val projection = buildList {
            add(MediaStore.Images.Media._ID)
            add(MediaStore.Images.Media.DISPLAY_NAME)
            add(MediaStore.Images.Media.MIME_TYPE)
            add(MediaStore.Images.Media.SIZE)
            add(MediaStore.Images.Media.DATE_ADDED)
            add(MediaStore.Images.Media.WIDTH)
            add(MediaStore.Images.Media.HEIGHT)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Images.Media.RELATIVE_PATH)
            }
        }.toTypedArray()

        context.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection,
            null,
            null,
            "${MediaStore.Images.Media.DATE_ADDED} DESC"
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
            val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            val widthCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
            val heightCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)
            val pathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
            } else -1

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                result.add(
                    GalleryMediaItem(
                        id = id,
                        uri = uri,
                        displayName = cursor.getString(nameCol) ?: "Photo_$id.jpg",
                        mimeType = cursor.getString(mimeCol) ?: "image/jpeg",
                        sizeBytes = cursor.getLong(sizeCol),
                        dateAddedSec = cursor.getLong(dateCol),
                        width = cursor.getInt(widthCol),
                        height = cursor.getInt(heightCol),
                        durationMs = 0L,
                        isVideo = false,
                        relativePath = if (pathCol >= 0) cursor.getString(pathCol) ?: "Pictures/" else "Pictures/"
                    )
                )
            }
        }
        return result
    }

    private fun queryVideos(context: Context): List<GalleryMediaItem> {
        val result = mutableListOf<GalleryMediaItem>()
        val projection = buildList {
            add(MediaStore.Video.Media._ID)
            add(MediaStore.Video.Media.DISPLAY_NAME)
            add(MediaStore.Video.Media.MIME_TYPE)
            add(MediaStore.Video.Media.SIZE)
            add(MediaStore.Video.Media.DATE_ADDED)
            add(MediaStore.Video.Media.WIDTH)
            add(MediaStore.Video.Media.HEIGHT)
            add(MediaStore.Video.Media.DURATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Video.Media.RELATIVE_PATH)
            }
        }.toTypedArray()

        context.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            projection,
            null,
            null,
            "${MediaStore.Video.Media.DATE_ADDED} DESC"
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
            val widthCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
            val heightCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
            val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val pathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
            } else -1

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                result.add(
                    GalleryMediaItem(
                        id = id,
                        uri = uri,
                        displayName = cursor.getString(nameCol) ?: "Video_$id.mp4",
                        mimeType = cursor.getString(mimeCol) ?: "video/mp4",
                        sizeBytes = cursor.getLong(sizeCol),
                        dateAddedSec = cursor.getLong(dateCol),
                        width = cursor.getInt(widthCol),
                        height = cursor.getInt(heightCol),
                        durationMs = cursor.getLong(durCol),
                        isVideo = true,
                        relativePath = if (pathCol >= 0) cursor.getString(pathCol) ?: "Movies/" else "Movies/"
                    )
                )
            }
        }
        return result
    }

    fun loadVideoThumbnail(context: Context, uri: Uri): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context.contentResolver.loadThumbnail(uri, Size(320, 320), null)
            } else {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    retriever.getFrameAtTime(0)
                } finally {
                    retriever.release()
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun loadDetails(context: Context, item: GalleryMediaItem): MediaDetailsInfo {
        var width = item.width
        var height = item.height
        var cameraModel: String? = null
        var iso: String? = null
        var exposure: String? = null
        var aperture: String? = null
        var bitrate: String? = null

        if (!item.isVideo) {
            try {
                context.contentResolver.openInputStream(item.uri)?.use { stream ->
                    val exif = ExifInterface(stream)
                    val make = exif.getAttribute(ExifInterface.TAG_MAKE)
                    val model = exif.getAttribute(ExifInterface.TAG_MODEL)
                    cameraModel = listOfNotNull(make, model).joinToString(" ").ifBlank { null }
                    iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
                    exposure = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.let { "${it}s" }
                    aperture = exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { "f/$it" }
                    if (width <= 0) width = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
                    if (height <= 0) height = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
                }
            } catch (_: Exception) {
            }
        } else {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, item.uri)
                if (width <= 0) {
                    width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                }
                if (height <= 0) {
                    height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                }
                val rawBitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()
                if (rawBitrate != null && rawBitrate > 0L) {
                    bitrate = String.format(java.util.Locale.US, "%.1f Mbps", rawBitrate / 1_000_000.0)
                }
            } catch (_: Exception) {
            } finally {
                retriever.release()
            }
        }

        val resolutionText = if (width > 0 && height > 0) "${width} × ${height}" else "Unknown"

        return MediaDetailsInfo(
            fileName = item.displayName,
            mediaType = item.mimeType,
            resolution = resolutionText,
            fileSize = formatFileSize(item.sizeBytes),
            dateFormatted = formatDateSec(item.dateAddedSec),
            locationPath = item.relativePath,
            durationFormatted = if (item.isVideo) formatDurationMs(item.durationMs) else null,
            cameraModel = cameraModel,
            iso = iso,
            exposureTime = exposure,
            aperture = aperture,
            bitrate = bitrate
        )
    }

    fun deleteMedia(context: Context, item: GalleryMediaItem): MediaMutationResult {
        return try {
            val deleted = context.contentResolver.delete(item.uri, null, null)
            if (deleted > 0) {
                MediaMutationResult.Success
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val pendingIntent = MediaStore.createDeleteRequest(context.contentResolver, listOf(item.uri))
                MediaMutationResult.NeedsPermission(pendingIntent.intentSender)
            } else {
                MediaMutationResult.Error("Unable to delete media.")
            }
        } catch (securityException: SecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val pendingIntent = MediaStore.createDeleteRequest(context.contentResolver, listOf(item.uri))
                MediaMutationResult.NeedsPermission(pendingIntent.intentSender)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                securityException is RecoverableSecurityException
            ) {
                MediaMutationResult.NeedsPermission(securityException.userAction.actionIntent.intentSender)
            } else {
                MediaMutationResult.Error("Permission denied to delete this file.")
            }
        } catch (e: Exception) {
            MediaMutationResult.Error("Delete failed: ${e.localizedMessage ?: "Unknown error"}")
        }
    }

    fun renameMedia(context: Context, item: GalleryMediaItem, newBaseName: String): MediaMutationResult {
        val cleaned = newBaseName.trim().replace(Regex("[/\\\\:*?\"<>|]"), "_")
        if (cleaned.isBlank()) {
            return MediaMutationResult.Error("File name cannot be empty.")
        }

        val extension = item.displayName.substringAfterLast('.', if (item.isVideo) "mp4" else "jpg")
        val finalName = if (cleaned.endsWith(".$extension", ignoreCase = true)) {
            cleaned
        } else {
            "$cleaned.$extension"
        }

        return try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, finalName)
            }
            val updated = context.contentResolver.update(item.uri, values, null, null)
            if (updated > 0) {
                MediaMutationResult.Success
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val pendingIntent = MediaStore.createWriteRequest(context.contentResolver, listOf(item.uri))
                MediaMutationResult.NeedsPermission(pendingIntent.intentSender)
            } else {
                MediaMutationResult.Error("Unable to rename file.")
            }
        } catch (securityException: SecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val pendingIntent = MediaStore.createWriteRequest(context.contentResolver, listOf(item.uri))
                MediaMutationResult.NeedsPermission(pendingIntent.intentSender)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                securityException is RecoverableSecurityException
            ) {
                MediaMutationResult.NeedsPermission(securityException.userAction.actionIntent.intentSender)
            } else {
                MediaMutationResult.Error("Permission denied to rename this file.")
            }
        } catch (e: Exception) {
            MediaMutationResult.Error("Rename failed: ${e.localizedMessage ?: "Unknown error"}")
        }
    }

    fun exportToDownloads(context: Context, item: GalleryMediaItem): String? {
        return try {
            val exportName = "Export_${item.displayName}"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, exportName)
                    put(MediaStore.Downloads.MIME_TYPE, item.mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/ProCamStudio")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val targetUri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return null
                context.contentResolver.openInputStream(item.uri)?.use { input ->
                    context.contentResolver.openOutputStream(targetUri)?.use { output ->
                        input.copyTo(output)
                    }
                }
                val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                context.contentResolver.update(targetUri, done, null, null)
                "Downloads/ProCamStudio/$exportName"
            } else {
                @Suppress("DEPRECATION")
                val downloadsDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "ProCamStudio"
                )
                if (!downloadsDir.exists()) downloadsDir.mkdirs()
                val outFile = File(downloadsDir, exportName)
                context.contentResolver.openInputStream(item.uri)?.use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output)
                    }
                }
                outFile.absolutePath
            }
        } catch (_: Exception) {
            null
        }
    }

    fun shareMedia(context: Context, item: GalleryMediaItem) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = item.mimeType
            putExtra(Intent.EXTRA_STREAM, item.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Share ${if (item.isVideo) "Video" else "Photo"}")
        context.startActivity(chooser)
    }
}
