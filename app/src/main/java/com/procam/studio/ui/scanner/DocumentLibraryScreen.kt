package com.procam.studio.ui.scanner

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.MergeType
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.procam.studio.scanner.DocSortOrder
import com.procam.studio.scanner.PdfCompression
import com.procam.studio.scanner.PdfPageSize
import com.procam.studio.scanner.ScannedDocument
import com.procam.studio.scanner.ScannerViewModel
import com.procam.studio.ui.theme.CameraBlack
import com.procam.studio.ui.theme.ProAmber
import com.procam.studio.ui.theme.ProRed
import com.procam.studio.ui.theme.SurfaceDark
import com.procam.studio.ui.theme.TextSecondary
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DocumentLibraryScreen(
    scannerViewModel: ScannerViewModel,
    onBack: () -> Unit,
    onNewScan: () -> Unit,
    onOpenDocument: (String) -> Unit,
    onAddPageToDocument: (String) -> Unit
) {
    val context = LocalContext.current
    val uiState by scannerViewModel.uiState.collectAsState()

    var showSortDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ScannedDocument?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<ScannedDocument?>(null) }
    var exportTarget by remember { mutableStateOf<ScannedDocument?>(null) }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        scannerViewModel.clearStatusMessage()
    }

    Scaffold(
        containerColor = CameraBlack,
        floatingActionButton = {
            if (uiState.isMergeMode && uiState.selectedMergeDocIds.size >= 2) {
                FloatingActionButton(
                    onClick = { scannerViewModel.mergeSelectedDocuments() },
                    containerColor = ProAmber,
                    contentColor = CameraBlack
                ) {
                    Icon(Icons.Rounded.MergeType, contentDescription = "Confirm Merge")
                }
            } else {
                FloatingActionButton(
                    onClick = {
                        scannerViewModel.startNewDocumentSession()
                        onNewScan()
                    },
                    containerColor = ProAmber,
                    contentColor = CameraBlack
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "New Document Scan")
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(CameraBlack)
        ) {
            // Top Bar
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
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Column {
                        Text(
                            text = if (uiState.isMergeMode) "Select 2+ Docs to Merge" else "Document Library",
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${uiState.filteredDocuments.size} document(s)",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }

                Row {
                    IconButton(onClick = { scannerViewModel.toggleMergeMode() }) {
                        Icon(
                            imageVector = Icons.Rounded.MergeType,
                            contentDescription = "Merge Documents",
                            tint = if (uiState.isMergeMode) ProAmber else Color.White
                        )
                    }
                    IconButton(onClick = { showSortDialog = true }) {
                        Icon(Icons.Rounded.SortByAlpha, contentDescription = "Sort Documents", tint = ProAmber)
                    }
                }
            }

            // Search Bar
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = { scannerViewModel.setSearchQuery(it) },
                placeholder = { Text("Search documents...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            )

            // Document List
            if (uiState.filteredDocuments.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = ProAmber.copy(alpha = 0.7f),
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("No scanned documents yet", color = TextSecondary)
                        Text("Tap + to scan or import a document", color = TextSecondary, fontSize = 12.sp)
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                ) {
                    items(uiState.filteredDocuments, key = { it.id }) { doc ->
                        val isSelectedForMerge = doc.id in uiState.selectedMergeDocIds
                        DocumentCard(
                            doc = doc,
                            isMergeMode = uiState.isMergeMode,
                            isSelectedForMerge = isSelectedForMerge,
                            onClick = {
                                if (uiState.isMergeMode) {
                                    scannerViewModel.toggleSelectDocForMerge(doc.id)
                                } else {
                                    scannerViewModel.openDocumentForEditing(doc.id)
                                    onOpenDocument(doc.id)
                                }
                            },
                            onAddPage = {
                                scannerViewModel.openDocumentForEditing(doc.id)
                                onAddPageToDocument(doc.id)
                            },
                            onRename = {
                                renameTarget = doc
                                renameText = doc.name
                            },
                            onSharePdf = {
                                scannerViewModel.exportPdf(
                                    doc = doc,
                                    pageSize = PdfPageSize.A4,
                                    compression = PdfCompression.MEDIUM,
                                    shareAfter = true,
                                    previewOnly = false
                                )
                            },
                            onExport = { exportTarget = doc },
                            onDelete = { deleteTarget = doc }
                        )
                    }
                }
            }
        }
    }

    if (showSortDialog) {
        AlertDialog(
            onDismissRequest = { showSortDialog = false },
            title = { Text("Sort Documents") },
            text = {
                Column {
                    DocSortOrder.entries.forEach { order ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    scannerViewModel.setSortOrder(order)
                                    showSortDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = uiState.sortOrder == order,
                                onClick = {
                                    scannerViewModel.setSortOrder(order)
                                    showSortDialog = false
                                }
                            )
                            Text(order.label, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSortDialog = false }) { Text("Close") }
            }
        )
    }

    renameTarget?.let { doc ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Document") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("Document name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scannerViewModel.renameDocument(doc.id, renameText)
                        renameTarget = null
                    }
                ) {
                    Text("Save", color = ProAmber, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }

    deleteTarget?.let { doc ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete Document?") },
            text = { Text("Delete \"${doc.name}\" and all ${doc.pages.size} page(s)?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        scannerViewModel.deleteDocument(doc.id)
                        deleteTarget = null
                    }
                ) {
                    Text("Delete", color = ProRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }

    exportTarget?.let { doc ->
        DocumentExportDialog(
            document = doc,
            onDismiss = { exportTarget = null },
            onExportPdf = { size, comp, share, preview ->
                exportTarget = null
                scannerViewModel.exportPdf(doc, size, comp, shareAfter = share, previewOnly = preview)
            },
            onExportImages = { asPng ->
                exportTarget = null
                scannerViewModel.exportImages(doc, asPng)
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
private fun DocumentCard(
    doc: ScannedDocument,
    isMergeMode: Boolean,
    isSelectedForMerge: Boolean,
    onClick: () -> Unit,
    onAddPage: () -> Unit,
    onRename: () -> Unit,
    onSharePdf: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val dateStr = remember(doc.updatedAtMs) {
        SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).format(Date(doc.updatedAtMs))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceDark)
            .border(
                width = if (isSelectedForMerge) 2.dp else 1.dp,
                color = if (isSelectedForMerge) ProAmber else Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isMergeMode) {
                Checkbox(checked = isSelectedForMerge, onCheckedChange = { onClick() })
            }

            // Cover Thumbnail
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(CameraBlack),
                contentAlignment = Alignment.Center
            ) {
                val coverPath = doc.pages.firstOrNull()?.processedPath
                if (coverPath != null) {
                    AsyncImage(
                        model = File(coverPath),
                        contentDescription = doc.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(Icons.Rounded.Description, contentDescription = null, tint = ProAmber)
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = doc.name,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${doc.pages.size} page(s) • $dateStr",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
            }
        }

        if (!isMergeMode) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onAddPage) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add Page", tint = Color(0xFF00E676))
                }
                IconButton(onClick = onRename) {
                    Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = "Rename", tint = Color.White)
                }
                IconButton(onClick = onExport) {
                    Icon(Icons.Rounded.PictureAsPdf, contentDescription = "Export PDF/Image", tint = ProAmber)
                }
                IconButton(onClick = onSharePdf) {
                    Icon(Icons.Rounded.Share, contentDescription = "Share PDF", tint = Color.White)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = ProRed)
                }
            }
        }
    }
}

@Composable
fun DocumentExportDialog(
    document: ScannedDocument,
    onDismiss: () -> Unit,
    onExportPdf: (PdfPageSize, PdfCompression, Boolean, Boolean) -> Unit,
    onExportImages: (asPng: Boolean) -> Unit
) {
    var selectedSize by remember { mutableStateOf(PdfPageSize.A4) }
    var selectedComp by remember { mutableStateOf(PdfCompression.HIGH) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export \"${document.name}\"") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("PDF Page Size", color = ProAmber, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PdfPageSize.entries.forEach { size ->
                        val active = selectedSize == size
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) ProAmber else Color.White.copy(alpha = 0.1f))
                                .clickable { selectedSize = size }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = size.label,
                                color = if (active) CameraBlack else Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text("PDF Compression", color = ProAmber, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PdfCompression.entries.forEach { comp ->
                        val active = selectedComp == comp
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) ProAmber else Color.White.copy(alpha = 0.1f))
                                .clickable { selectedComp = comp }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = comp.label,
                                color = if (active) CameraBlack else Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                TextButton(
                    onClick = { onExportPdf(selectedSize, selectedComp, false, true) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Preview PDF", color = ProAmber, fontWeight = FontWeight.Bold)
                }
                TextButton(
                    onClick = { onExportPdf(selectedSize, selectedComp, false, false) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Save PDF to Downloads", color = Color(0xFF00E676), fontWeight = FontWeight.Bold)
                }
                TextButton(
                    onClick = { onExportPdf(selectedSize, selectedComp, true, false) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Share PDF", color = Color.White)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    TextButton(onClick = { onExportImages(false) }) {
                        Text("Export JPG", color = Color.White)
                    }
                    TextButton(onClick = { onExportImages(true) }) {
                        Text("Export PNG", color = Color.White)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun PdfPreviewDialog(
    pdfFile: File,
    onDismiss: () -> Unit
) {
    var pageCount by remember { mutableIntStateOf(0) }
    var currentPageIdx by remember { mutableIntStateOf(0) }
    var renderedBitmap by remember { mutableStateOf<Bitmap?>(null) }

    DisposableEffect(pdfFile, currentPageIdx) {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            pageCount = renderer.pageCount
            if (pageCount > 0) {
                val safeIdx = currentPageIdx.coerceIn(0, pageCount - 1)
                val page = renderer.openPage(safeIdx)
                val bmp = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(android.graphics.Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                page.close()
                renderedBitmap?.recycle()
                renderedBitmap = bmp
            }
        } catch (_: Exception) {
        } finally {
            try { renderer?.close() } catch (_: Exception) {}
            try { pfd?.close() } catch (_: Exception) {}
        }
        onDispose { }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("PDF Preview (${currentPageIdx + 1} / ${pageCount.coerceAtLeast(1)})") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val bmp = renderedBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "PDF Page Preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(360.dp)
                            .background(Color.White)
                    )
                } else {
                    Text("Unable to render PDF preview")
                }

                if (pageCount > 1) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        TextButton(
                            enabled = currentPageIdx > 0,
                            onClick = { currentPageIdx-- }
                        ) { Text("Prev") }
                        TextButton(
                            enabled = currentPageIdx < pageCount - 1,
                            onClick = { currentPageIdx++ }
                        ) { Text("Next") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = ProAmber) }
        }
    )
}
