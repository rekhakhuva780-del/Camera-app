package com.procam.studio.ui.scanner

import android.graphics.Bitmap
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
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
import com.procam.studio.scanner.DocEnhanceMode
import com.procam.studio.scanner.DocPageEditState
import com.procam.studio.scanner.DocQuad
import com.procam.studio.scanner.DocumentImageProcessor
import com.procam.studio.scanner.NormPoint
import com.procam.studio.scanner.PdfCompression
import com.procam.studio.scanner.PdfPageSize
import com.procam.studio.scanner.ScannerViewModel
import com.procam.studio.ui.theme.CameraBlack
import com.procam.studio.ui.theme.ProAmber
import com.procam.studio.ui.theme.ProRed
import com.procam.studio.ui.theme.SurfaceDark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private enum class DocEditorPanel { ENHANCE, ADJUST, PAGES }
private enum class DocAdjustSlider(val label: String, val min: Float, val max: Float) {
    BRIGHTNESS("Brightness", -100f, 100f),
    CONTRAST("Contrast", -100f, 100f),
    SHARPNESS("Sharpness", 0f, 100f),
    SHADOW("Shadow Fix", 0f, 100f),
    WHITEN("Whiten BG", 0f, 100f)
}

@Composable
fun DocumentEditorScreen(
    scannerViewModel: ScannerViewModel,
    onBackToLibrary: () -> Unit,
    onAddPageViaCamera: () -> Unit,
    onRetakePageViaCamera: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uiState by scannerViewModel.uiState.collectAsState()
    val activeDoc = uiState.activeDocument
    val activePage = uiState.activePage

    var isCropMode by remember { mutableStateOf(false) }
    var activePanel by remember { mutableStateOf(DocEditorPanel.ENHANCE) }
    var activeSlider by remember { mutableStateOf(DocAdjustSlider.SHADOW) }
    var showExportDialog by remember { mutableStateOf(false) }

    var editState by remember(activePage?.id) {
        mutableStateOf(activePage?.editState ?: DocPageEditState())
    }
    val undoStack = remember(activePage?.id) { mutableStateListOf<DocPageEditState>() }
    val redoStack = remember(activePage?.id) { mutableStateListOf<DocPageEditState>() }

    fun pushEditState(updated: DocPageEditState) {
        if (updated == editState) return
        undoStack.add(editState)
        if (undoStack.size > 20) undoStack.removeAt(0)
        redoStack.clear()
        editState = updated
    }

    var originalPreviewBmp by remember(activePage?.id) { mutableStateOf<Bitmap?>(null) }
    var renderedBmp by remember(activePage?.id) { mutableStateOf<Bitmap?>(null) }
    var isRendering by remember { mutableStateOf(true) }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        scannerViewModel.clearStatusMessage()
    }

    LaunchedEffect(activePage?.originalPath) {
        val path = activePage?.originalPath ?: return@LaunchedEffect
        isRendering = true
        val loaded = withContext(Dispatchers.IO) {
            DocumentImageProcessor.loadOrientedBitmap(path, 1280)
        }
        originalPreviewBmp?.recycle()
        originalPreviewBmp = loaded
        isRendering = false
    }

    LaunchedEffect(originalPreviewBmp, editState, isCropMode) {
        val src = originalPreviewBmp ?: return@LaunchedEffect
        delay(55L)
        val processed = withContext(Dispatchers.Default) {
            if (isCropMode) {
                src.copy(Bitmap.Config.ARGB_8888, true)
            } else {
                DocumentImageProcessor.processPage(src, editState, applyPerspective = true)
            }
        }
        val old = renderedBmp
        renderedBmp = processed
        if (old != null && old != src && old != processed) old.recycle()
    }

    DisposableEffect(Unit) {
        onDispose {
            renderedBmp?.recycle()
            originalPreviewBmp?.recycle()
        }
    }

    if (activeDoc == null || activePage == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CameraBlack),
            contentAlignment = Alignment.Center
        ) {
            Text("No document selected", color = Color.White)
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraBlack)
    ) {
        // Top Toolbar: Back | Crop | Auto Crop | Undo | Redo | Restore | Save
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceDark)
                .statusBarsPadding()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBackToLibrary) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Library", tint = Color.White)
                }
                Text(
                    text = "Page ${uiState.activePageIndex + 1}/${activeDoc.pages.size}",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { isCropMode = !isCropMode }) {
                    Icon(
                        imageVector = Icons.Rounded.Crop,
                        contentDescription = "Manual 4-Corner Crop",
                        tint = if (isCropMode) ProAmber else Color.White
                    )
                }
                IconButton(
                    onClick = {
                        val src = originalPreviewBmp ?: return@IconButton
                        scope.launch {
                            val detected = withContext(Dispatchers.Default) {
                                DocumentImageProcessor.detectDocumentQuad(src)
                            }
                            pushEditState(editState.copy(quad = detected))
                            Toast.makeText(context, "Auto Crop Applied", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = "Auto Crop", tint = ProAmber)
                }
                IconButton(
                    enabled = undoStack.isNotEmpty(),
                    onClick = {
                        if (undoStack.isNotEmpty()) {
                            redoStack.add(editState)
                            editState = undoStack.removeAt(undoStack.lastIndex)
                        }
                    }
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = "Undo",
                        tint = if (undoStack.isNotEmpty()) Color.White else Color.White.copy(alpha = 0.3f)
                    )
                }
                IconButton(
                    enabled = redoStack.isNotEmpty(),
                    onClick = {
                        if (redoStack.isNotEmpty()) {
                            undoStack.add(editState)
                            editState = redoStack.removeAt(redoStack.lastIndex)
                        }
                    }
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Redo,
                        contentDescription = "Redo",
                        tint = if (redoStack.isNotEmpty()) Color.White else Color.White.copy(alpha = 0.3f)
                    )
                }
                IconButton(
                    onClick = {
                        pushEditState(
                            DocPageEditState(
                                quad = DocQuad.fullFrame(),
                                enhanceMode = DocEnhanceMode.ORIGINAL_COLOR
                            )
                        )
                    }
                ) {
                    Icon(Icons.Rounded.Restore, contentDescription = "Restore Original", tint = Color.White)
                }
                IconButton(
                    onClick = {
                        isCropMode = false
                        scannerViewModel.savePageEdit(activePage.id, editState)
                    }
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = "Save Page", tint = Color(0xFF00E676))
                }
            }
        }

        // Center Document Preview + Interactive 4-Corner Perspective Crop Overlay
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            val bmp = renderedBmp
            if (isRendering || bmp == null) {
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
                        contentDescription = "Scanned Document Page",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )

                    if (isCropMode && boxSize.width > 0 && boxSize.height > 0) {
                        QuadCropOverlay(
                            containerSize = boxSize,
                            imageWidth = bmp.width,
                            imageHeight = bmp.height,
                            quad = editState.quad,
                            onQuadChange = { newQuad ->
                                editState = editState.copy(quad = newQuad)
                            }
                        )
                    }
                }
            }

            if (uiState.isProcessing) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.5f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = ProAmber)
                }
            }
        }

        // Bottom Controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceDark)
                .navigationBarsPadding()
                .padding(top = 8.dp, bottom = 10.dp)
        ) {
            when (activePanel) {
                DocEditorPanel.ENHANCE -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DocEnhanceMode.entries.forEach { mode ->
                            val selected = editState.enhanceMode == mode
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) ProAmber else Color.White.copy(alpha = 0.12f))
                                    .clickable { pushEditState(editState.copy(enhanceMode = mode)) }
                                    .padding(horizontal = 13.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    text = mode.label,
                                    color = if (selected) CameraBlack else Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                DocEditorPanel.ADJUST -> {
                    val currentVal = when (activeSlider) {
                        DocAdjustSlider.BRIGHTNESS -> editState.brightness
                        DocAdjustSlider.CONTRAST -> editState.contrast
                        DocAdjustSlider.SHARPNESS -> editState.sharpness
                        DocAdjustSlider.SHADOW -> editState.shadowRemoval
                        DocAdjustSlider.WHITEN -> editState.backgroundWhiten
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${activeSlider.label}: ${currentVal.roundToInt()}",
                            color = ProAmber,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(102.dp)
                        )
                        Slider(
                            value = currentVal,
                            onValueChange = { v ->
                                editState = when (activeSlider) {
                                    DocAdjustSlider.BRIGHTNESS -> editState.copy(brightness = v)
                                    DocAdjustSlider.CONTRAST -> editState.copy(contrast = v)
                                    DocAdjustSlider.SHARPNESS -> editState.copy(sharpness = v)
                                    DocAdjustSlider.SHADOW -> editState.copy(shadowRemoval = v)
                                    DocAdjustSlider.WHITEN -> editState.copy(backgroundWhiten = v)
                                }
                            },
                            valueRange = activeSlider.min..activeSlider.max,
                            colors = SliderDefaults.colors(
                                thumbColor = ProAmber,
                                activeTrackColor = ProAmber
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                pushEditState(editState.copy(rotationDegrees = (editState.rotationDegrees + 90) % 360))
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = "Rotate", tint = ProAmber)
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DocAdjustSlider.entries.forEach { slider ->
                            val selected = slider == activeSlider
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) ProAmber else Color.White.copy(alpha = 0.1f))
                                    .clickable { activeSlider = slider }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = slider.label,
                                    color = if (selected) CameraBlack else Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                DocEditorPanel.PAGES -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Switch between pages
                        activeDoc.pages.forEachIndexed { idx, _ ->
                            val selected = idx == uiState.activePageIndex
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) ProAmber else Color.White.copy(alpha = 0.12f))
                                    .clickable { scannerViewModel.setActivePageIndex(idx) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = "P${idx + 1}",
                                    color = if (selected) CameraBlack else Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        // Reorder Left / Right
                        IconButton(
                            enabled = uiState.activePageIndex > 0,
                            onClick = { scannerViewModel.movePage(uiState.activePageIndex, uiState.activePageIndex - 1) }
                        ) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Move Page Left", tint = Color.White)
                        }
                        IconButton(
                            enabled = uiState.activePageIndex < activeDoc.pages.lastIndex,
                            onClick = { scannerViewModel.movePage(uiState.activePageIndex, uiState.activePageIndex + 1) }
                        ) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = "Move Page Right", tint = Color.White)
                        }

                        // Retake Page
                        IconButton(onClick = { onRetakePageViaCamera(activePage.id) }) {
                            Icon(Icons.Rounded.CameraAlt, contentDescription = "Retake Page", tint = ProAmber)
                        }

                        // Add New Page
                        IconButton(onClick = onAddPageViaCamera) {
                            Icon(Icons.Rounded.Add, contentDescription = "Add Page", tint = Color(0xFF00E676))
                        }

                        // Delete Current Page
                        IconButton(
                            onClick = {
                                scannerViewModel.deletePage(activePage.id, onDocumentEmpty = onBackToLibrary)
                            }
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete Page", tint = ProRed)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Bottom Mode Tabs + Export PDF Action
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(
                        DocEditorPanel.ENHANCE to "Filters",
                        DocEditorPanel.ADJUST to "Adjust",
                        DocEditorPanel.PAGES to "Pages (${activeDoc.pages.size})"
                    ).forEach { (panel, title) ->
                        val selected = activePanel == panel
                        Text(
                            text = title,
                            color = if (selected) ProAmber else Color.White.copy(alpha = 0.65f),
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { activePanel = panel }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(ProAmber)
                        .clickable {
                            scannerViewModel.savePageEdit(activePage.id, editState)
                            showExportDialog = true
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PictureAsPdf,
                        contentDescription = "Export PDF",
                        tint = CameraBlack,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("EXPORT", color = CameraBlack, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (showExportDialog) {
        DocumentExportDialog(
            document = activeDoc,
            onDismiss = { showExportDialog = false },
            onExportPdf = { size, comp, share, preview ->
                showExportDialog = false
                scannerViewModel.exportPdf(activeDoc, size, comp, shareAfter = share, previewOnly = preview)
            },
            onExportImages = { asPng ->
                showExportDialog = false
                scannerViewModel.exportImages(activeDoc, asPng)
            }
        )
    }

    uiState.previewPdfFile?.let { pdfFile ->
        PdfPreviewDialog(
            pdfFile = pdfFile,
            onDismiss = { scannerViewModel.dismissPdfPreview() }
        )
    }
}

@Composable
private fun QuadCropOverlay(
    containerSize: IntSize,
    imageWidth: Int,
    imageHeight: Int,
    quad: DocQuad,
    onQuadChange: (DocQuad) -> Unit
) {
    val scale = min(
        containerSize.width.toFloat() / imageWidth.coerceAtLeast(1),
        containerSize.height.toFloat() / imageHeight.coerceAtLeast(1)
    )
    val drawnW = imageWidth * scale
    val drawnH = imageHeight * scale
    val ox = (containerSize.width - drawnW) / 2f
    val oy = (containerSize.height - drawnH) / 2f

    var draggedCorner by remember { mutableStateOf(-1) }
    var currentQuad by remember { mutableStateOf(quad) }
    LaunchedEffect(quad) { currentQuad = quad }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(drawnW, drawnH) {
                detectDragGestures(
                    onDragStart = { start ->
                        val pts = listOf(
                            Offset(ox + currentQuad.topLeft.x * drawnW, oy + currentQuad.topLeft.y * drawnH),
                            Offset(ox + currentQuad.topRight.x * drawnW, oy + currentQuad.topRight.y * drawnH),
                            Offset(ox + currentQuad.bottomRight.x * drawnW, oy + currentQuad.bottomRight.y * drawnH),
                            Offset(ox + currentQuad.bottomLeft.x * drawnW, oy + currentQuad.bottomLeft.y * drawnH)
                        )
                        var bestIdx = -1
                        var bestDist = 80f
                        pts.forEachIndexed { idx, pt ->
                            val d = hypot(start.x - pt.x, start.y - pt.y)
                            if (d < bestDist) {
                                bestDist = d
                                bestIdx = idx
                            }
                        }
                        draggedCorner = bestIdx
                    },
                    onDragEnd = { draggedCorner = -1 },
                    onDragCancel = { draggedCorner = -1 },
                    onDrag = { change, dragAmount ->
                        if (draggedCorner < 0) return@detectDragGestures
                        change.consume()
                        val dx = dragAmount.x / drawnW.coerceAtLeast(1f)
                        val dy = dragAmount.y / drawnH.coerceAtLeast(1f)
                        val updated = when (draggedCorner) {
                            0 -> currentQuad.copy(
                                topLeft = NormPoint(
                                    (currentQuad.topLeft.x + dx).coerceIn(0f, 0.9f),
                                    (currentQuad.topLeft.y + dy).coerceIn(0f, 0.9f)
                                )
                            )
                            1 -> currentQuad.copy(
                                topRight = NormPoint(
                                    (currentQuad.topRight.x + dx).coerceIn(0.1f, 1f),
                                    (currentQuad.topRight.y + dy).coerceIn(0f, 0.9f)
                                )
                            )
                            2 -> currentQuad.copy(
                                bottomRight = NormPoint(
                                    (currentQuad.bottomRight.x + dx).coerceIn(0.1f, 1f),
                                    (currentQuad.bottomRight.y + dy).coerceIn(0.1f, 1f)
                                )
                            )
                            else -> currentQuad.copy(
                                bottomLeft = NormPoint(
                                    (currentQuad.bottomLeft.x + dx).coerceIn(0f, 0.9f),
                                    (currentQuad.bottomLeft.y + dy).coerceIn(0.1f, 1f)
                                )
                            )
                        }
                        currentQuad = updated
                        onQuadChange(updated)
                    }
                )
            }
    ) {
        val tl = Offset(ox + currentQuad.topLeft.x * drawnW, oy + currentQuad.topLeft.y * drawnH)
        val tr = Offset(ox + currentQuad.topRight.x * drawnW, oy + currentQuad.topRight.y * drawnH)
        val br = Offset(ox + currentQuad.bottomRight.x * drawnW, oy + currentQuad.bottomRight.y * drawnH)
        val bl = Offset(ox + currentQuad.bottomLeft.x * drawnW, oy + currentQuad.bottomLeft.y * drawnH)

        val path = Path().apply {
            moveTo(tl.x, tl.y)
            lineTo(tr.x, tr.y)
            lineTo(br.x, br.y)
            lineTo(bl.x, bl.y)
            close()
        }
        drawPath(path, color = ProAmber.copy(alpha = 0.16f))
        drawPath(path, color = ProAmber, style = Stroke(width = 2.5.dp.toPx()))

        listOf(tl, tr, br, bl).forEach { corner ->
            drawCircle(color = ProAmber, radius = 11.dp.toPx(), center = corner)
            drawCircle(color = CameraBlack, radius = 5.dp.toPx(), center = corner)
        }
    }
}
