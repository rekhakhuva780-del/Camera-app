package com.procam.studio.ui.scanner

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.procam.studio.scanner.DocQuad
import com.procam.studio.scanner.DocumentImageProcessor
import com.procam.studio.scanner.ScannerViewModel
import com.procam.studio.ui.theme.CameraBlack
import com.procam.studio.ui.theme.OverlayScrim
import com.procam.studio.ui.theme.ProAmber
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.abs

@Composable
fun DocumentScannerCameraScreen(
    scannerViewModel: ScannerViewModel,
    onBack: () -> Unit,
    onOpenEditor: () -> Unit,
    onOpenLibrary: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by scannerViewModel.uiState.collectAsState()

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val captureExecutor = remember { Executors.newSingleThreadExecutor() }
    val mainExecutor = remember { ContextCompat.getMainExecutor(context) }

    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var torchOn by remember { mutableStateOf(false) }
    var autoCaptureEnabled by remember { mutableStateOf(false) }
    var isCapturingNow by remember { mutableStateOf(false) }
    var liveQuad by remember { mutableStateOf(DocQuad()) }
    var lastAnalyzedMs by remember { mutableLongStateOf(0L) }
    var stableFrames by remember { mutableStateOf(0) }

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            scannerViewModel.importGalleryUris(uris, onReadyToEdit = onOpenEditor)
        }
    }

    fun captureScanNow() {
        val cap = imageCapture ?: return
        if (isCapturingNow || uiState.isProcessing) return
        isCapturingNow = true

        val tempFile = File(context.cacheDir, "scan_raw_${System.currentTimeMillis()}.jpg")
        val options = ImageCapture.OutputFileOptions.Builder(tempFile).build()
        cap.takePicture(
            options,
            captureExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    mainExecutor.execute {
                        isCapturingNow = false
                        scannerViewModel.ingestCapturedFile(tempFile, onReadyToEdit = onOpenEditor)
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    mainExecutor.execute {
                        isCapturingNow = false
                        Toast.makeText(context, "Scan capture failed", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    LaunchedEffect(lifecycleOwner) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .build()
                imageCapture = capture

                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                    try {
                        val now = System.currentTimeMillis()
                        if (now - lastAnalyzedMs >= 450L) {
                            lastAnalyzedMs = now
                            val bmp = imageProxy.toBitmap()
                            val detected = DocumentImageProcessor.detectDocumentQuad(bmp)
                            bmp.recycle()

                            val prev = liveQuad
                            val diff = abs(detected.topLeft.x - prev.topLeft.x) +
                                abs(detected.topLeft.y - prev.topLeft.y) +
                                abs(detected.bottomRight.x - prev.bottomRight.x) +
                                abs(detected.bottomRight.y - prev.bottomRight.y)

                            mainExecutor.execute {
                                liveQuad = detected
                                if (autoCaptureEnabled && !isCapturingNow && !uiState.isProcessing) {
                                    if (diff < 0.09f) {
                                        stableFrames++
                                        if (stableFrames >= 3) {
                                            stableFrames = 0
                                            captureScanNow()
                                        }
                                    } else {
                                        stableFrames = 0
                                    }
                                } else {
                                    stableFrames = 0
                                }
                            }
                        }
                    } catch (_: Exception) {
                    } finally {
                        imageProxy.close()
                    }
                }

                provider.unbindAll()
                boundCamera = provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    capture,
                    analysis
                )
            } catch (e: Exception) {
                Toast.makeText(context, "Scanner camera error: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
            }
        }, mainExecutor)
    }

    DisposableEffect(Unit) {
        onDispose {
            analysisExecutor.shutdown()
            captureExecutor.shutdown()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraBlack)
    ) {
        // Large Live Scanner Preview
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )

        // Live Document Edge Detection Overlay
        Canvas(modifier = Modifier.fillMaxSize()) {
            val tl = Offset(liveQuad.topLeft.x * size.width, liveQuad.topLeft.y * size.height)
            val tr = Offset(liveQuad.topRight.x * size.width, liveQuad.topRight.y * size.height)
            val br = Offset(liveQuad.bottomRight.x * size.width, liveQuad.bottomRight.y * size.height)
            val bl = Offset(liveQuad.bottomLeft.x * size.width, liveQuad.bottomLeft.y * size.height)

            val path = Path().apply {
                moveTo(tl.x, tl.y)
                lineTo(tr.x, tr.y)
                lineTo(br.x, br.y)
                lineTo(bl.x, bl.y)
                close()
            }
            drawPath(path, color = Color(0x2800E676))
            drawPath(path, color = Color(0xFF00E676), style = Stroke(width = 2.5.dp.toPx()))

            listOf(tl, tr, br, bl).forEach { pt ->
                drawCircle(color = ProAmber, radius = 6.dp.toPx(), center = pt)
            }
        }

        // Top Scanner Control Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(OverlayScrim)
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to Camera",
                        tint = Color.White
                    )
                }
                Column {
                    Text(
                        text = "DOC SCANNER",
                        color = ProAmber,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        letterSpacing = 1.2.sp
                    )
                    val activeCount = uiState.activeDocument?.pages?.size ?: 0
                    Text(
                        text = if (uiState.retakePageId != null) {
                            "Retaking page"
                        } else if (activeCount > 0) {
                            "$activeCount page(s) in current doc"
                        } else {
                            "Align document inside frame"
                        },
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 11.sp
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                // Auto Capture Toggle
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (autoCaptureEnabled) Color(0xFF00C853) else Color.White.copy(alpha = 0.14f))
                        .clickable { autoCaptureEnabled = !autoCaptureEnabled }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = "Auto Capture",
                        tint = if (autoCaptureEnabled) CameraBlack else Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (autoCaptureEnabled) " AUTO" else " MANUAL",
                        color = if (autoCaptureEnabled) CameraBlack else Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Flash / Torch Toggle
                if (boundCamera?.cameraInfo?.hasFlashUnit() == true) {
                    IconButton(
                        onClick = {
                            torchOn = !torchOn
                            boundCamera?.cameraControl?.enableTorch(torchOn)
                        }
                    ) {
                        Icon(
                            imageVector = if (torchOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                            contentDescription = "Scanner Flash",
                            tint = if (torchOn) ProAmber else Color.White
                        )
                    }
                }
            }
        }

        // Bottom Scanner Controls: Gallery Import | Capture | Document Library
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(OverlayScrim)
                .navigationBarsPadding()
                .padding(horizontal = 28.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (uiState.activeDocument != null && uiState.activeDocument!!.pages.isNotEmpty()) {
                Surface(
                    color = ProAmber,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .padding(bottom = 14.dp)
                        .clickable { onOpenEditor() }
                ) {
                    Text(
                        text = "Review & Edit (${uiState.activeDocument!!.pages.size} pages) →",
                        color = CameraBlack,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Gallery Import
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { galleryPickerLauncher.launch("image/*") }
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = "Import from Gallery",
                            tint = Color.White
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Import", color = Color.White, fontSize = 11.sp)
                }

                // Manual Capture Shutter Button
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .border(4.dp, Color(0xFF00E676), CircleShape)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable(enabled = !isCapturingNow && !uiState.isProcessing) {
                            captureScanNow()
                        }
                )

                // Document Library Button
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable(onClick = onOpenLibrary)
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(ProAmber.copy(alpha = 0.2f))
                            .border(1.dp, ProAmber, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderCopy,
                            contentDescription = "Document Library",
                            tint = ProAmber
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Library (${uiState.documents.size})", color = ProAmber, fontSize = 11.sp)
                }
            }
        }

        // Processing Spinner
        if (isCapturingNow || uiState.isProcessing) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = ProAmber)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Processing Document...", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
