package com.procam.studio.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.DngCreator
import android.hardware.camera2.TotalCaptureResult
import android.media.Image
import android.media.ImageReader
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.util.Log
import java.text.SimpleDateFormat
import java.util.Locale

class RawCaptureHelper(private val context: Context) {

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun captureRawDng(
        cameraId: String,
        proSettings: ProManualSettings,
        onSaved: (Uri) -> Unit,
        onError: (String) -> Unit,
        onComplete: () -> Unit
    ) {
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val characteristics = try {
            cameraManager.getCameraCharacteristics(cameraId)
        } catch (e: Exception) {
            onError("Failed to read camera characteristics for RAW.")
            onComplete()
            return
        }

        val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val rawSize = map?.getOutputSizes(ImageFormat.RAW_SENSOR)?.maxByOrNull { it.width * it.height }
        if (rawSize == null) {
            onError("RAW/DNG sensor output is not supported on this lens.")
            onComplete()
            return
        }

        val thread = HandlerThread("RawCaptureThread").apply { start() }
        val handler = Handler(thread.looper)

        var cameraDevice: CameraDevice? = null
        var imageReader: ImageReader? = null
        var pendingImage: Image? = null
        var pendingResult: TotalCaptureResult? = null
        var finished = false

        fun cleanup() {
            if (finished) return
            finished = true
            try {
                pendingImage?.close()
            } catch (_: Exception) {
            }
            try {
                imageReader?.close()
            } catch (_: Exception) {
            }
            try {
                cameraDevice?.close()
            } catch (_: Exception) {
            }
            thread.quitSafely()
            onComplete()
        }

        fun trySaveDng() {
            val img = pendingImage ?: return
            val res = pendingResult ?: return
            try {
                val name = "RAW_${SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(System.currentTimeMillis())}.dng"
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, "image/x-adobe-dng")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ProCamStudio")
                    }
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                if (uri == null) {
                    onError("Could not create MediaStore entry for DNG.")
                } else {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        DngCreator(characteristics, res).use { dngCreator ->
                            dngCreator.writeImage(out, img)
                        }
                    }
                    onSaved(uri)
                }
            } catch (e: Exception) {
                Log.e(TAG, "DNG write failed", e)
                onError("RAW save failed: ${e.localizedMessage ?: "Unknown error"}")
            } finally {
                cleanup()
            }
        }

        imageReader = ImageReader.newInstance(rawSize.width, rawSize.height, ImageFormat.RAW_SENSOR, 2).apply {
            setOnImageAvailableListener({ reader ->
                pendingImage = reader.acquireLatestImage()
                trySaveDng()
            }, handler)
        }

        try {
            cameraManager.openCamera(
                cameraId,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(device: CameraDevice) {
                        cameraDevice = device
                        try {
                            val surface = imageReader!!.surface
                            device.createCaptureSession(
                                listOf(surface),
                                object : CameraCaptureSession.StateCallback() {
                                    override fun onConfigured(session: CameraCaptureSession) {
                                        try {
                                            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
                                            builder.addTarget(surface)

                                            if (proSettings.manualIso != null || proSettings.manualShutterNs != null) {
                                                builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                                                proSettings.manualIso?.let {
                                                    builder.set(CaptureRequest.SENSOR_SENSITIVITY, it)
                                                }
                                                proSettings.manualShutterNs?.let {
                                                    builder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, it)
                                                }
                                            }
                                            if (proSettings.manualFocusDistance != null) {
                                                builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                                                builder.set(CaptureRequest.LENS_FOCUS_DISTANCE, proSettings.manualFocusDistance)
                                            }
                                            builder.set(CaptureRequest.CONTROL_AWB_MODE, proSettings.whiteBalance.camera2Value)

                                            session.capture(
                                                builder.build(),
                                                object : CameraCaptureSession.CaptureCallback() {
                                                    override fun onCaptureCompleted(
                                                        session: CameraCaptureSession,
                                                        request: CaptureRequest,
                                                        result: TotalCaptureResult
                                                    ) {
                                                        pendingResult = result
                                                        trySaveDng()
                                                    }
                                                },
                                                handler
                                            )
                                        } catch (e: Exception) {
                                            onError("RAW capture request failed: ${e.localizedMessage}")
                                            cleanup()
                                        }
                                    }

                                    override fun onConfigureFailed(session: CameraCaptureSession) {
                                        onError("RAW capture session failed to configure.")
                                        cleanup()
                                    }
                                },
                                handler
                            )
                        } catch (e: Exception) {
                            onError("RAW session error: ${e.localizedMessage}")
                            cleanup()
                        }
                    }

                    override fun onDisconnected(device: CameraDevice) {
                        onError("Camera disconnected during RAW capture.")
                        cleanup()
                    }

                    override fun onError(device: CameraDevice, error: Int) {
                        onError("Camera2 error ($error) during RAW capture.")
                        cleanup()
                    }
                },
                handler
            )
        } catch (e: Exception) {
            onError("Unable to open camera for RAW: ${e.localizedMessage}")
            cleanup()
        }
    }

    companion object {
        private const val TAG = "RawCaptureHelper"
    }
}
