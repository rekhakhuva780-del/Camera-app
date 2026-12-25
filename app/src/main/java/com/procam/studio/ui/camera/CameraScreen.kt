package com.procam.studio.ui.camera

import android.net.Uri
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.procam.studio.camera.CameraViewModel
import com.procam.studio.camera.FlashOption
import com.procam.studio.ui.theme.CameraBlack
import com.procam.studio.ui.theme.OverlayScrim
import com.procam.studio.ui.theme.ProAmber
import com.procam.studio.ui.theme.ProRed
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun CameraScreen(
    viewModel: CameraViewModel,
    onOpenQuickPreview: (Uri) -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var showShutterFlash by remember { mutableStateOf(false) }

    LaunchedEffect(lifecycleOwner) {
        viewModel.bindCamera(lifecycleOwner, previewView)
    }

    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            delay(1000)
            focusPoint = null
        }
    }

    LaunchedEffect(uiState.statusMessage) {
        if (uiState.statusMessage != null) {
            delay(1800)
            viewModel.clearStatusMessage()
        }
    }

    LaunchedEffect(uiState.isCapturing) {
        if (uiState.isCapturing) {
            showShutterFlash = true
            delay(110)
            showShutterFlash = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraBlack)
    ) {
        // Live CameraX Viewfinder with Tap-to-Focus and Pinch-to-Zoom
        AndroidView(
            factory = { previewView },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoom, _ ->
                        if (zoom != 1f) {
                            viewModel.applyPinchZoom(zoom)
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        focusPoint = offset
                        viewModel.tapToFocus(previewView, offset.x, offset.y)
                    }
                }
        )

        // Focus Reticle Overlay
        focusPoint?.let { point ->
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    color = ProAmber,
                    radius = 44.dp.toPx(),
                    center = point,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }

        // Brief Shutter Feedback Flash
        AnimatedVisibility(
            visible = showShutterFlash,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.6f))
            )
        }

        // Top DSLR Control Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(OverlayScrim)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "PROCAM",
                color = ProAmber,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                style = MaterialTheme.typography.labelLarge
            )

            if (uiState.capabilities.hasFlash) {
                IconButton(onClick = { viewModel.cycleFlashMode() }) {
                    val icon = when (uiState.flashOption) {
                        FlashOption.AUTO -> Icons.Rounded.FlashAuto
                        FlashOption.ON -> Icons.Rounded.FlashOn
                        FlashOption.OFF -> Icons.Rounded.FlashOff
                    }
                    Icon(
                        imageVector = icon,
                        contentDescription = "Flash ${uiState.flashOption.label}",
                        tint = if (uiState.flashOption == FlashOption.ON) ProAmber else Color.White
                    )
                }
            }
        }

        // Transient Status / Error Pill
        val bannerText = uiState.errorMessage ?: uiState.statusMessage
        AnimatedVisibility(
            visible = bannerText != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 64.dp)
        ) {
            Surface(
                color = if (uiState.errorMessage != null) ProRed else OverlayScrim,
                shape = RoundedCornerShape(20.dp)
            ) {
                Text(
                    text = bannerText.orEmpty(),
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        // Bottom DSLR Controls (Zoom Selector + Mode Label + Shutter + Thumbnail)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(OverlayScrim)
                .navigationBarsPadding()
                .padding(top = 12.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Dynamic Zoom Presets (only shown if hardware supports zoom)
            if (uiState.capabilities.isZoomSupported) {
                ZoomSelectorRow(
                    currentZoom = uiState.currentZoomRatio,
                    minZoom = uiState.capabilities.minZoomRatio,
                    maxZoom = uiState.capabilities.maxZoomRatio,
                    onSelectZoom = { viewModel.setZoomRatio(it) }
                )
                Spacer(modifier = Modifier.height(14.dp))
            }

            // Active Mode Indicator
            Text(
                text = "PHOTO",
                color = ProAmber,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.5.sp
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Main Shutter Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Last Captured Photo Thumbnail
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(1.5.dp, Color.White.copy(alpha = 0.6f), CircleShape)
                        .clickable(enabled = uiState.lastCapturedUri != null) {
                            uiState.lastCapturedUri?.let(onOpenQuickPreview)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (uiState.lastCapturedUri != null) {
                        AsyncImage(
                            model = uiState.lastCapturedUri,
                            contentDescription = "Last captured photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = "No photos yet",
                            tint = Color.White.copy(alpha = 0.7f)
                        )
                    }
                }

                // Large DSLR Shutter Button
                val shutterScale by animateFloatAsState(
                    targetValue = if (uiState.isCapturing) 0.88f else 1f,
                    label = "shutter_scale"
                )
                Box(
                    modifier = Modifier
                        .size(78.dp)
                        .scale(shutterScale)
                        .clip(CircleShape)
                        .border(4.dp, Color.White, CircleShape)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(if (uiState.isCameraReady) Color.White else Color.Gray)
                        .clickable(enabled = uiState.isCameraReady && !uiState.isCapturing) {
                            viewModel.capturePhoto()
                        }
                )

                // Balanced right spacer (reserved for Camera Switch in Stage 2)
                Spacer(modifier = Modifier.size(54.dp))
            }
        }
    }
}

@Composable
private fun ZoomSelectorRow(
    currentZoom: Float,
    minZoom: Float,
    maxZoom: Float,
    onSelectZoom: (Float) -> Unit
) {
    val presets = remember(minZoom, maxZoom) {
        buildList {
            if (minZoom < 0.8f) add(minZoom)
            add(1f)
            if (maxZoom >= 2f) add(2f)
            if (maxZoom >= 5f) add(5f)
        }.distinct()
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        presets.forEach { preset ->
            val isSelected = kotlin.math.abs(currentZoom - preset) < 0.15f
            val label = if (isSelected) {
                String.format(Locale.US, "%.1fx", currentZoom)
            } else {
                if (preset < 1f) String.format(Locale.US, "%.1f", preset)
                else "${preset.toInt()}x"
            }

            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        if (isSelected) ProAmber else Color.Black.copy(alpha = 0.55f)
                    )
                    .border(
                        width = 1.dp,
                        color = if (isSelected) ProAmber else Color.White.copy(alpha = 0.35f),
                        shape = CircleShape
                    )
                    .clickable { onSelectZoom(preset) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (isSelected) CameraBlack else Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
