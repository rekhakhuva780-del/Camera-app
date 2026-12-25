package com.procam.studio.ui.editor

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.procam.studio.editor.AdjustTool
import com.procam.studio.editor.CropRect
import com.procam.studio.editor.EditorTab
import com.procam.studio.editor.PhotoEditParams
import com.procam.studio.editor.PhotoFilter
import com.procam.studio.editor.PhotoProcessor
import com.procam.studio.ui.theme.CameraBlack
import com.procam.studio.ui.theme.ProAmber
import com.procam.studio.ui.theme.SurfaceDark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private enum class CropHandle { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, MOVE }

@Composable
fun PhotoEditorScreen(
    photoUri: Uri,
    onBack: () -> Unit,
    onSaved: (Uri) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sourcePreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var displayBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }

    var params by remember { mutableStateOf(PhotoEditParams()) }
    var activeTab by remember { mutableStateOf(EditorTab.ADJUST) }
    var activeTool by remember { mutableStateOf(AdjustTool.EXPOSURE) }

    // Load preview bitmap on background thread
    LaunchedEffect(photoUri) {
        isLoading = true
        val loaded = withContext(Dispatchers.IO) {
            PhotoProcessor.loadOrientedBitmap(context, photoUri, maxDimension = 1280)
        }
        sourcePreviewBitmap = loaded
        displayBitmap = loaded
        isLoading = false
    }

    // Re-render preview whenever edits change (in CROP tab, show full image with draggable crop box)
    LaunchedEffect(sourcePreviewBitmap, params, activeTab) {
        val base = sourcePreviewBitmap ?: return@LaunchedEffect
        delay(45L)
        val rendered = withContext(Dispatchers.Default) {
            PhotoProcessor.applyEdits(
                source = base,
                params = params,
                applyCrop = activeTab != EditorTab.CROP
            )
        }
        val old = displayBitmap
        displayBitmap = rendered
        if (old != null && old != base && old != rendered) {
            old.recycle()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val disp = displayBitmap
            val src = sourcePreviewBitmap
            if (disp != null && disp != src) disp.recycle()
            src?.recycle()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraBlack)
    ) {
        // Top Editor Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceDark)
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, enabled = !isSaving) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }
                Text(
                    text = "Photo Editor",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { params = PhotoEditParams() },
                    enabled = params.isModified() && !isSaving
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Restore,
                        contentDescription = "Restore Original",
                        tint = if (params.isModified()) ProAmber else Color.White.copy(alpha = 0.3f)
                    )
                }

                if (isSaving) {
                    CircularProgressIndicator(
                        color = ProAmber,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .size(22.dp)
                    )
                } else {
                    IconButton(
                        onClick = {
                            scope.launch {
                                isSaving = true
                                val savedUri = withContext(Dispatchers.IO) {
                                    val fullBitmap = PhotoProcessor.loadOrientedBitmap(
                                        context,
                                        photoUri,
                                        maxDimension = 4096
                                    ) ?: return@withContext null
                                    val finalBitmap = PhotoProcessor.applyEdits(
                                        source = fullBitmap,
                                        params = params,
                                        applyCrop = true
                                    )
                                    val outUri = PhotoProcessor.saveEditedBitmap(context, finalBitmap)
                                    if (finalBitmap != fullBitmap) finalBitmap.recycle()
                                    fullBitmap.recycle()
                                    outUri
                                }
                                isSaving = false
                                if (savedUri != null) {
                                    Toast.makeText(context, "Edited photo saved to Gallery", Toast.LENGTH_SHORT).show()
                                    onSaved(savedUri)
                                } else {
                                    Toast.makeText(context, "Failed to save edited photo", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        enabled = !isLoading && sourcePreviewBitmap != null
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Save Edited Image",
                            tint = ProAmber
                        )
                    }
                }
            }
        }

        // Center Image Preview + Optional Interactive Crop Overlay
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            val bmp = displayBitmap
            if (isLoading || bmp == null) {
                CircularProgressIndicator(color = ProAmber)
            } else {
                var boxSize by remember { mutableStateOf(IntSize.Zero) }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { boxSize = it },
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Edited Photo Preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )

                    if (activeTab == EditorTab.CROP && boxSize.width > 0 && boxSize.height > 0) {
                        InteractiveCropOverlay(
                            containerSize = boxSize,
                            imageWidth = bmp.width,
                            imageHeight = bmp.height,
                            cropRect = params.cropRect,
                            onCropChange = { updated -> params = params.copy(cropRect = updated) }
                        )
                    }
                }
            }
        }

        // Bottom Tool Area
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceDark)
                .navigationBarsPadding()
                .padding(top = 10.dp, bottom = 12.dp)
        ) {
            when (activeTab) {
                EditorTab.ADJUST -> {
                    val value = params.getToolValue(activeTool)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${activeTool.label}: ${value.roundToInt()}",
                            color = ProAmber,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(108.dp)
                        )
                        Slider(
                            value = value,
                            onValueChange = { params = params.withToolValue(activeTool, it) },
                            valueRange = activeTool.min..activeTool.max,
                            colors = SliderDefaults.colors(
                                thumbColor = ProAmber,
                                activeTrackColor = ProAmber,
                                inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "0",
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.White.copy(alpha = 0.12f))
                                .clickable { params = params.withToolValue(activeTool, 0f) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AdjustTool.entries.forEach { tool ->
                            val selected = tool == activeTool
                            val toolVal = params.getToolValue(tool).roundToInt()
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) ProAmber else Color.White.copy(alpha = 0.1f))
                                    .clickable { activeTool = tool }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = if (toolVal != 0) "${tool.label} ($toolVal)" else tool.label,
                                    color = if (selected) CameraBlack else Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                EditorTab.FILTERS -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        PhotoFilter.entries.forEach { filter ->
                            val selected = params.filter == filter
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) ProAmber else Color.White.copy(alpha = 0.1f))
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) ProAmber else Color.White.copy(alpha = 0.25f),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable { params = params.copy(filter = filter) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = filter.label,
                                    color = if (selected) CameraBlack else Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                EditorTab.CROP -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CropActionChip(
                            label = "Auto Crop",
                            icon = Icons.Rounded.AutoFixHigh,
                            onClick = {
                                val src = sourcePreviewBitmap ?: return@CropActionChip
                                scope.launch {
                                    val autoRect = withContext(Dispatchers.Default) {
                                        PhotoProcessor.computeAutoCrop(
                                            src,
                                            params.rotationDegrees,
                                            params.flipHorizontal,
                                            params.flipVertical
                                        )
                                    }
                                    params = params.copy(cropRect = autoRect)
                                }
                            }
                        )
                        CropActionChip(
                            label = "Rotate 90°",
                            icon = Icons.AutoMirrored.Rounded.RotateRight,
                            onClick = {
                                params = params.copy(rotationDegrees = (params.rotationDegrees + 90) % 360)
                            }
                        )
                        CropActionChip(
                            label = "Flip H",
                            icon = Icons.Rounded.Flip,
                            onClick = {
                                params = params.copy(flipHorizontal = !params.flipHorizontal)
                            }
                        )
                        CropActionChip(
                            label = "Flip V",
                            icon = Icons.Rounded.Flip,
                            onClick = {
                                params = params.copy(flipVertical = !params.flipVertical)
                            }
                        )
                        CropActionChip(
                            label = "Reset Crop",
                            icon = Icons.Rounded.Crop,
                            onClick = {
                                params = params.copy(cropRect = CropRect())
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Main Editor Category Tabs
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                EditorTab.entries.forEach { tab ->
                    val selected = activeTab == tab
                    Text(
                        text = tab.label,
                        color = if (selected) ProAmber else Color.White.copy(alpha = 0.65f),
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        letterSpacing = 1.2.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { activeTab = tab }
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CropActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = ProAmber,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun InteractiveCropOverlay(
    containerSize: IntSize,
    imageWidth: Int,
    imageHeight: Int,
    cropRect: CropRect,
    onCropChange: (CropRect) -> Unit
) {
    val scale = min(
        containerSize.width.toFloat() / imageWidth.coerceAtLeast(1),
        containerSize.height.toFloat() / imageHeight.coerceAtLeast(1)
    )
    val drawnW = imageWidth * scale
    val drawnH = imageHeight * scale
    val offsetX = (containerSize.width - drawnW) / 2f
    val offsetY = (containerSize.height - drawnH) / 2f

    var activeHandle by remember { mutableStateOf<CropHandle?>(null) }
    var currentCrop by remember { mutableStateOf(cropRect) }
    LaunchedEffect(cropRect) { currentCrop = cropRect }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(drawnW, drawnH) {
                detectDragGestures(
                    onDragStart = { start ->
                        val l = offsetX + currentCrop.left * drawnW
                        val t = offsetY + currentCrop.top * drawnH
                        val r = offsetX + currentCrop.right * drawnW
                        val b = offsetY + currentCrop.bottom * drawnH
                        val hitRadius = 64f
                        activeHandle = when {
                            hypot(start.x - l, start.y - t) <= hitRadius -> CropHandle.TOP_LEFT
                            hypot(start.x - r, start.y - t) <= hitRadius -> CropHandle.TOP_RIGHT
                            hypot(start.x - l, start.y - b) <= hitRadius -> CropHandle.BOTTOM_LEFT
                            hypot(start.x - r, start.y - b) <= hitRadius -> CropHandle.BOTTOM_RIGHT
                            start.x in l..r && start.y in t..b -> CropHandle.MOVE
                            else -> null
                        }
                    },
                    onDragEnd = { activeHandle = null },
                    onDragCancel = { activeHandle = null },
                    onDrag = { change, dragAmount ->
                        val handle = activeHandle ?: return@detectDragGestures
                        change.consume()
                        val dx = dragAmount.x / drawnW.coerceAtLeast(1f)
                        val dy = dragAmount.y / drawnH.coerceAtLeast(1f)
                        val minSize = 0.15f

                        val updated = when (handle) {
                            CropHandle.TOP_LEFT -> currentCrop.copy(
                                left = (currentCrop.left + dx).coerceIn(0f, currentCrop.right - minSize),
                                top = (currentCrop.top + dy).coerceIn(0f, currentCrop.bottom - minSize)
                            )
                            CropHandle.TOP_RIGHT -> currentCrop.copy(
                                right = (currentCrop.right + dx).coerceIn(currentCrop.left + minSize, 1f),
                                top = (currentCrop.top + dy).coerceIn(0f, currentCrop.bottom - minSize)
                            )
                            CropHandle.BOTTOM_LEFT -> currentCrop.copy(
                                left = (currentCrop.left + dx).coerceIn(0f, currentCrop.right - minSize),
                                bottom = (currentCrop.bottom + dy).coerceIn(currentCrop.top + minSize, 1f)
                            )
                            CropHandle.BOTTOM_RIGHT -> currentCrop.copy(
                                right = (currentCrop.right + dx).coerceIn(currentCrop.left + minSize, 1f),
                                bottom = (currentCrop.bottom + dy).coerceIn(currentCrop.top + minSize, 1f)
                            )
                            CropHandle.MOVE -> {
                                val wFrac = currentCrop.right - currentCrop.left
                                val hFrac = currentCrop.bottom - currentCrop.top
                                val newL = (currentCrop.left + dx).coerceIn(0f, 1f - wFrac)
                                val newT = (currentCrop.top + dy).coerceIn(0f, 1f - hFrac)
                                CropRect(newL, newT, newL + wFrac, newT + hFrac)
                            }
                        }
                        currentCrop = updated
                        onCropChange(updated)
                    }
                )
            }
    ) {
        val l = offsetX + currentCrop.left * drawnW
        val t = offsetY + currentCrop.top * drawnH
        val r = offsetX + currentCrop.right * drawnW
        val b = offsetY + currentCrop.bottom * drawnH

        // Dimmed outside regions
        val scrim = Color.Black.copy(alpha = 0.55f)
        drawRect(scrim, Offset(offsetX, offsetY), Size(drawnW, (t - offsetY).coerceAtLeast(0f)))
        drawRect(scrim, Offset(offsetX, b), Size(drawnW, (offsetY + drawnH - b).coerceAtLeast(0f)))
        drawRect(scrim, Offset(offsetX, t), Size((l - offsetX).coerceAtLeast(0f), (b - t).coerceAtLeast(0f)))
        drawRect(scrim, Offset(r, t), Size((offsetX + drawnW - r).coerceAtLeast(0f), (b - t).coerceAtLeast(0f)))

        // Crop border
        drawRect(
            color = ProAmber,
            topLeft = Offset(l, t),
            size = Size(r - l, b - t),
            style = Stroke(width = 2.dp.toPx())
        )

        // Rule-of-thirds grid inside crop box
        val gridColor = Color.White.copy(alpha = 0.45f)
        val thirdW = (r - l) / 3f
        val thirdH = (b - t) / 3f
        for (i in 1..2) {
            drawLine(gridColor, Offset(l + thirdW * i, t), Offset(l + thirdW * i, b), 1.dp.toPx())
            drawLine(gridColor, Offset(l, t + thirdH * i), Offset(r, t + thirdH * i), 1.dp.toPx())
        }

        // 4 Corner Handles
        val handleRadius = 9.dp.toPx()
        listOf(
            Offset(l, t),
            Offset(r, t),
            Offset(l, b),
            Offset(r, b)
        ).forEach { corner ->
            drawCircle(color = ProAmber, radius = handleRadius, center = corner)
            drawCircle(color = CameraBlack, radius = handleRadius * 0.45f, center = corner)
        }
    }
}
