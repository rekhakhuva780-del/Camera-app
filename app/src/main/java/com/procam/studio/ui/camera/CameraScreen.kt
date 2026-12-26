package com.procam.studio.ui.camera

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BurstMode
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.GridOff
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoStable
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.procam.studio.camera.AspectRatioOption
import com.procam.studio.camera.CameraViewModel
import com.procam.studio.camera.CaptureMode
import com.procam.studio.camera.FlashOption
import com.procam.studio.camera.GridMode
import com.procam.studio.camera.RecordingState
import com.procam.studio.camera.TimerOption
import com.procam.studio.settings.SettingsRepository
import com.procam.studio.ui.theme.CameraBlack
import com.procam.studio.ui.theme.OverlayScrim
import com.procam.studio.ui.theme.ProAmber
import com.procam.studio.ui.theme.ProRed
import com.procam.studio.util.ShutterEvents
import com.procam.studio.util.rememberDeviceRollDegrees
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun CameraScreen(
    viewModel: CameraViewModel,
    onOpenGallery: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDocScanner: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val appSettings by remember { SettingsRepository.getInstance(context) }.settings.collectAsState()
    val rollDegrees by rememberDeviceRollDegrees(enabled = uiState.isLevelEnabled)

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var showShutterFlash by remember { mutableStateOf(false) }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.toggleVideoRecording()
    }

    fun performShutterAction() {
        val state = viewModel.uiState.value
        if (!state.isCameraReady || state.isCapturing || state.isBurstCapturing ||
            state.isEncodingTimeLapse || state.isStitchingPanorama
        ) return

        when (state.captureMode) {
            CaptureMode.VIDEO, CaptureMode.SLOW_MO -> {
                if (state.recordingState == RecordingState.IDLE) {
                    val hasAudio = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (hasAudio) {
                        viewModel.toggleVideoRecording()
                    } else {
                        audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                } else {
                    viewModel.toggleVideoRecording()
                }
            }
            CaptureMode.TIME_LAPSE -> viewModel.toggleTimeLapse()
            CaptureMode.PANORAMA -> viewModel.capturePanoramaFrame()
            else -> viewModel.triggerStillCapture()
        }
    }

    DisposableEffect(Unit) {
        ShutterEvents.isCameraScreenActive = true
        onDispose {
            ShutterEvents.isCameraScreenActive = false
        }
    }

    LaunchedEffect(Unit) {
        ShutterEvents.volumeShutterClicks.collect {
            performShutterAction()
        }
    }

    val isVideoFamily = uiState.captureMode == CaptureMode.VIDEO || uiState.captureMode == CaptureMode.SLOW_MO
    val isBusySession = uiState.recordingState != RecordingState.IDLE ||
        uiState.isTimeLapseRunning ||
        uiState.isPanoramaCapturing

    LaunchedEffect(
        lifecycleOwner,
        uiState.captureMode,
        uiState.cameraLens,
        uiState.isHdrEnabled,
        uiState.aspectRatio,
        uiState.videoQuality,
        uiState.videoFps,
        uiState.isStabilizationEnabled,
        appSettings.imageQuality
    ) {
        if (!isBusySession) {
            viewModel.bindCamera(lifecycleOwner, previewView)
        }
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
            delay(100)
            showShutterFlash = false
        }
    }

    val isRecordingActive = uiState.recordingState != RecordingState.IDLE

    val viewfinderModifier = if (isVideoFamily || uiState.aspectRatio == AspectRatioOption.FULL || uiState.captureMode == CaptureMode.PANORAMA) {
        Modifier.fillMaxSize()
    } else {
        val ratio = when (uiState.aspectRatio) {
            AspectRatioOption.RATIO_4_3 -> 3f / 4f
            AspectRatioOption.RATIO_16_9 -> 9f / 16f
            AspectRatioOption.RATIO_1_1 -> 1f
            AspectRatioOption.FULL -> 9f / 16f
        }
        Modifier
            .fillMaxWidth()
            .aspectRatio(ratio)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraBlack)
    ) {
        Box(
            modifier = viewfinderModifier
                .align(Alignment.Center)
                .clip(RoundedCornerShape(0.dp))
        ) {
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

            GridOverlay(gridMode = uiState.gridMode)

            if (uiState.isLevelEnabled) {
                LevelIndicatorOverlay(rollDegrees = rollDegrees)
            }

            // Live Funny Overlay (Frames, Props, Mirror Line, Distortion Guide)
            if (uiState.captureMode == CaptureMode.FUNNY) {
                FunnyViewfinderOverlay(
                    effect = uiState.funnyEffect,
                    memeTopText = uiState.memeTopText,
                    memeBottomText = uiState.memeBottomText
                )
            }

            if (uiState.captureMode == CaptureMode.PANORAMA) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cy = size.height / 2f
                    drawLine(
                        color = ProAmber.copy(alpha = 0.75f),
                        start = Offset(0f, cy),
                        end = Offset(size.width, cy),
                        strokeWidth = 2.dp.toPx()
                    )
                }
            }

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
        }

        TimerCountdownOverlay(secondsRemaining = uiState.countdownSeconds)

        if (uiState.isEncodingTimeLapse || uiState.isStitchingPanorama) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = ProAmber)
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = if (uiState.isEncodingTimeLapse) "Creating Time Lapse MP4..." else "Stitching Panorama...",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showShutterFlash,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
            )
        }

        // Top DSLR Control Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(OverlayScrim)
                .statusBarsPadding()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            when {
                isRecordingActive -> {
                    RecordingTimerBadge(
                        durationSec = uiState.recordingDurationSec,
                        isPaused = uiState.recordingState == RecordingState.PAUSED
                    )
                }
                uiState.isTimeLapseRunning -> {
                    Surface(color = ProRed, shape = RoundedCornerShape(16.dp)) {
                        Text(
                            text = "TLAPSE • ${uiState.timeLapseFramesCaptured} frames",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
                uiState.isPanoramaCapturing -> {
                    Surface(color = ProAmber, shape = RoundedCornerShape(16.dp)) {
                        Text(
                            text = "PANO • ${uiState.panoramaFrameCount} / 6 frames",
                            color = CameraBlack,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
                else -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(0.dp)
                    ) {
                        IconButton(onClick = { viewModel.cycleGridMode() }) {
                            Icon(
                                imageVector = if (uiState.gridMode == GridMode.OFF) Icons.Rounded.GridOff else Icons.Rounded.GridOn,
                                contentDescription = "Grid",
                                tint = if (uiState.gridMode != GridMode.OFF) ProAmber else Color.White
                            )
                        }

                        IconButton(onClick = { viewModel.toggleLevelIndicator() }) {
                            Icon(
                                imageVector = Icons.Rounded.Straighten,
                                contentDescription = "Level Indicator",
                                tint = if (uiState.isLevelEnabled) ProAmber else Color.White
                            )
                        }

                        if (!isVideoFamily && uiState.captureMode != CaptureMode.TIME_LAPSE && uiState.captureMode != CaptureMode.PANORAMA) {
                            IconButton(onClick = { viewModel.cycleTimer() }) {
                                Icon(
                                    imageVector = Icons.Rounded.Timer,
                                    contentDescription = "Timer",
                                    tint = if (uiState.timerOption != TimerOption.OFF) ProAmber else Color.White
                                )
                            }

                            TopControlPill(
                                text = uiState.aspectRatio.label,
                                isActive = uiState.aspectRatio != AspectRatioOption.RATIO_4_3,
                                onClick = { viewModel.cycleAspectRatio() }
                            )
                        }

                        if (uiState.captureMode == CaptureMode.PHOTO) {
                            IconButton(onClick = { viewModel.toggleBurstMode() }) {
                                Icon(
                                    imageVector = Icons.Rounded.BurstMode,
                                    contentDescription = "Burst Capture",
                                    tint = if (uiState.isBurstModeEnabled) ProAmber else Color.White
                                )
                            }
                            if (uiState.capabilities.isHdrSupported) {
                                TopControlPill(
                                    text = "HDR",
                                    isActive = uiState.isHdrEnabled,
                                    onClick = { viewModel.toggleHdr() }
                                )
                            }
                        }

                        if (uiState.captureMode == CaptureMode.TIME_LAPSE) {
                            TopControlPill(
                                text = uiState.timeLapseInterval.label,
                                isActive = true,
                                onClick = { viewModel.cycleTimeLapseInterval() }
                            )
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                if (uiState.captureMode == CaptureMode.PRO) {
                    IconButton(onClick = { viewModel.toggleProPanel() }) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "Toggle Pro Controls",
                            tint = if (uiState.isProPanelExpanded) ProAmber else Color.White
                        )
                    }
                }

                if (uiState.captureMode == CaptureMode.VIDEO && !isRecordingActive) {
                    if (uiState.capabilities.supportedVideoQualities.size > 1) {
                        TopControlPill(
                            text = uiState.videoQuality.label,
                            isActive = true,
                            onClick = { viewModel.cycleVideoQuality() }
                        )
                    }
                    if (uiState.capabilities.supportedVideoFps.size > 1) {
                        TopControlPill(
                            text = uiState.videoFps.label,
                            isActive = uiState.videoFps.fps == 60,
                            onClick = { viewModel.cycleVideoFps() }
                        )
                    }
                    if (uiState.capabilities.isVideoStabilizationSupported) {
                        IconButton(onClick = { viewModel.toggleStabilization() }) {
                            Icon(
                                imageVector = Icons.Rounded.VideoStable,
                                contentDescription = "Video Stabilization",
                                tint = if (uiState.isStabilizationEnabled) ProAmber else Color.White
                            )
                        }
                    }
                }

                if (uiState.captureMode == CaptureMode.SLOW_MO && !isRecordingActive) {
                    TopControlPill(
                        text = "${uiState.capabilities.maxSupportedFps}fps",
                        isActive = true,
                        onClick = {}
                    )
                }

                if (uiState.capabilities.hasFlash) {
                    val useTorchControl = isVideoFamily || uiState.captureMode == CaptureMode.MACRO
                    if (useTorchControl) {
                        IconButton(onClick = { viewModel.toggleTorch() }) {
                            Icon(
                                imageVector = if (uiState.isTorchEnabled) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                                contentDescription = "Torch",
                                tint = if (uiState.isTorchEnabled) ProAmber else Color.White
                            )
                        }
                    } else if (uiState.captureMode != CaptureMode.PANORAMA) {
                        IconButton(onClick = { viewModel.cycleFlashMode() }) {
                            val icon = when (uiState.flashOption) {
                                FlashOption.AUTO -> Icons.Rounded.FlashAuto
                                FlashOption.ON -> Icons.Rounded.FlashOn
                                FlashOption.OFF -> Icons.Rounded.FlashOff
                            }
                            Icon(
                                imageVector = icon,
                                contentDescription = "Flash",
                                tint = if (uiState.flashOption == FlashOption.ON) ProAmber else Color.White
                            )
                        }
                    }
                }

                if (!isBusySession) {
                    IconButton(onClick = onOpenDocScanner) {
                        Icon(
                            imageVector = Icons.Rounded.DocumentScanner,
                            contentDescription = "Document Scanner",
                            tint = ProAmber
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings",
                            tint = Color.White
                        )
                    }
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
                .padding(top = 60.dp)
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

        // Bottom Controls Stack
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(OverlayScrim)
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Funny Photo Effects Bar
            AnimatedVisibility(visible = uiState.captureMode == CaptureMode.FUNNY) {
                FunnyEffectsBar(
                    selectedEffect = uiState.funnyEffect,
                    intensity = uiState.funnyIntensity,
                    memeTopText = uiState.memeTopText,
                    memeBottomText = uiState.memeBottomText,
                    onSelectEffect = { viewModel.selectFunnyEffect(it) },
                    onIntensityChange = { viewModel.setFunnyIntensity(it) },
                    onUpdateMemeText = { top, bottom -> viewModel.setMemeText(top, bottom) }
                )
            }

            AnimatedVisibility(
                visible = uiState.captureMode == CaptureMode.PRO && uiState.isProPanelExpanded
            ) {
                ProControlsPanel(
                    capabilities = uiState.capabilities.proCapabilities,
                    settings = uiState.proSettings,
                    selectedTab = uiState.selectedProTab,
                    onSelectTab = { viewModel.selectProTab(it) },
                    onEvChange = { viewModel.setEvIndex(it) },
                    onIsoChange = { viewModel.setManualIso(it) },
                    onShutterChange = { viewModel.setManualShutter(it) },
                    onFocusChange = { viewModel.setManualFocus(it) },
                    onWhiteBalanceChange = { viewModel.setWhiteBalance(it) },
                    onToggleRaw = { viewModel.toggleRawCapture() },
                    onResetAll = { viewModel.resetProSettings() }
                )
            }

            AnimatedVisibility(visible = uiState.captureMode == CaptureMode.MACRO) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "MACRO FOCUS",
                        color = ProAmber,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Slider(
                        value = uiState.macroFocusFraction,
                        onValueChange = { viewModel.setMacroFocusFraction(it) },
                        valueRange = 0.4f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = ProAmber,
                            activeTrackColor = ProAmber,
                            inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (uiState.capabilities.isZoomSupported && !uiState.isPanoramaCapturing) {
                ZoomSelectorRow(
                    currentZoom = uiState.currentZoomRatio,
                    minZoom = uiState.capabilities.minZoomRatio,
                    maxZoom = uiState.capabilities.maxZoomRatio,
                    onSelectZoom = { viewModel.setZoomRatio(it) }
                )
                Spacer(modifier = Modifier.height(10.dp))
            }

            if (!isBusySession) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    uiState.capabilities.availableModes.forEach { mode ->
                        val isSelected = uiState.captureMode == mode
                        Text(
                            text = mode.label,
                            color = if (isSelected) ProAmber else Color.White.copy(alpha = 0.7f),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            letterSpacing = 1.2.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { viewModel.selectCaptureMode(mode) }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            } else {
                val activeLabel = when {
                    uiState.recordingState == RecordingState.PAUSED -> "PAUSED"
                    isRecordingActive -> "RECORDING"
                    uiState.isTimeLapseRunning -> "TIME LAPSE ACTIVE"
                    uiState.isPanoramaCapturing -> "PAN RIGHT & TAP SHUTTER"
                    else -> ""
                }
                Text(
                    text = activeLabel,
                    color = if (uiState.isPanoramaCapturing) ProAmber else ProRed,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp)
                    .padding(bottom = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                when {
                    isRecordingActive -> {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.16f))
                                .border(1.5.dp, Color.White, CircleShape)
                                .clickable { viewModel.togglePauseResumeRecording() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (uiState.recordingState == RecordingState.PAUSED) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                contentDescription = "Pause or Resume",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    uiState.isPanoramaCapturing -> {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(ProRed.copy(alpha = 0.22f))
                                .border(1.5.dp, ProRed, CircleShape)
                                .clickable { viewModel.cancelPanorama() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Cancel Panorama",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    else -> {
                        val lastMedia = uiState.lastCapturedMedia
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.12f))
                                .border(1.5.dp, Color.White.copy(alpha = 0.6f), CircleShape)
                                .clickable(enabled = !uiState.isTimeLapseRunning) { onOpenGallery() },
                            contentAlignment = Alignment.Center
                        ) {
                            if (lastMedia != null) {
                                if (lastMedia.isVideo) {
                                    Icon(
                                        imageVector = Icons.Rounded.Videocam,
                                        contentDescription = "Open Gallery",
                                        tint = ProAmber,
                                        modifier = Modifier.size(28.dp)
                                    )
                                } else {
                                    AsyncImage(
                                        model = lastMedia.uri,
                                        contentDescription = "Open Gallery",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.PhotoLibrary,
                                    contentDescription = "Open Gallery",
                                    tint = Color.White.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }
                }

                // Center Shutter Button
                val shutterScale by animateFloatAsState(
                    targetValue = if (uiState.isCapturing) 0.88f else 1f,
                    label = "shutter_scale"
                )
                val isRedButton = isVideoFamily || uiState.captureMode == CaptureMode.TIME_LAPSE
                val isStopSquare = isRecordingActive || uiState.isTimeLapseRunning

                Box(
                    modifier = Modifier
                        .size(78.dp)
                        .scale(shutterScale)
                        .clip(CircleShape)
                        .border(
                            width = 4.dp,
                            color = if (uiState.captureMode == CaptureMode.PRO ||
                                uiState.captureMode == CaptureMode.PANORAMA ||
                                uiState.captureMode == CaptureMode.FUNNY
                            ) ProAmber else Color.White,
                            shape = CircleShape
                        )
                        .padding(6.dp)
                        .clickable { performShutterAction() },
                    contentAlignment = Alignment.Center
                ) {
                    if (!isRedButton) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(if (uiState.isCameraReady) Color.White else Color.Gray)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(if (isStopSquare) 30.dp else 62.dp)
                                .clip(if (isStopSquare) RoundedCornerShape(6.dp) else CircleShape)
                                .background(if (uiState.isCameraReady) ProRed else Color.Gray)
                        )
                    }
                }

                val canSwitchLens = uiState.capabilities.hasBackCamera && uiState.capabilities.hasFrontCamera
                when {
                    uiState.isPanoramaCapturing && uiState.panoramaFrameCount >= 2 -> {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(ProAmber)
                                .clickable { viewModel.finishPanorama() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Finish Panorama",
                                tint = CameraBlack,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    canSwitchLens && !isBusySession -> {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.14f))
                                .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                                .clickable { viewModel.switchCamera() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Cameraswitch,
                                contentDescription = "Switch Camera",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    else -> {
                        Spacer(modifier = Modifier.size(54.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun RecordingTimerBadge(durationSec: Long, isPaused: Boolean) {
    val minutes = durationSec / 60
    val seconds = durationSec % 60
    val formatted = String.format(Locale.US, "%02d:%02d", minutes, seconds)

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black.copy(alpha = 0.65f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(if (isPaused) ProAmber else ProRed)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = formatted,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp
        )
    }
}

@Composable
private fun TopControlPill(
    text: String,
    isActive: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (isActive) ProAmber.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.12f))
            .border(
                width = 1.dp,
                color = if (isActive) ProAmber else Color.White.copy(alpha = 0.35f),
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (isActive) ProAmber else Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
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
                    .background(if (isSelected) ProAmber else Color.Black.copy(alpha = 0.55f))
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
