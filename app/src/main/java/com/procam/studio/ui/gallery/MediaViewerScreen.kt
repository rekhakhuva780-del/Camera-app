package com.procam.studio.ui.gallery

import android.app.Activity
import android.net.Uri
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.procam.studio.gallery.GalleryMediaItem
import com.procam.studio.gallery.GalleryRepository
import com.procam.studio.gallery.GalleryViewModel
import com.procam.studio.gallery.MediaDetailsInfo
import com.procam.studio.ui.theme.CameraBlack
import com.procam.studio.ui.theme.OverlayScrim
import com.procam.studio.ui.theme.ProAmber
import com.procam.studio.ui.theme.ProRed
import com.procam.studio.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun MediaViewerScreen(
    mediaUri: Uri,
    isVideoFallback: Boolean,
    galleryViewModel: GalleryViewModel,
    onBack: () -> Unit,
    onEditPhoto: (Uri) -> Unit
) {
    val context = LocalContext.current
    val uiState by galleryViewModel.uiState.collectAsState()

    val item = remember(uiState.allItems, mediaUri) {
        galleryViewModel.findByUri(mediaUri) ?: GalleryMediaItem(
            id = 0L,
            uri = mediaUri,
            displayName = if (isVideoFallback) "Video.mp4" else "Photo.jpg",
            mimeType = if (isVideoFallback) "video/mp4" else "image/jpeg",
            sizeBytes = 0L,
            dateAddedSec = System.currentTimeMillis() / 1000L,
            width = 0,
            height = 0,
            durationMs = 0L,
            isVideo = isVideoFallback,
            relativePath = ""
        )
    }

    var showDeleteDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var renameInput by remember(item.displayName) {
        mutableStateOf(item.displayName.substringBeforeLast('.'))
    }
    var detailsInfo by remember { mutableStateOf<MediaDetailsInfo?>(null) }

    // Scoped Storage permission launcher for Android 10–15 Delete / Rename
    val intentSenderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        galleryViewModel.onPermissionResult(
            granted = result.resultCode == Activity.RESULT_OK,
            onDeletedAfterGrant = onBack
        )
    }

    LaunchedEffect(uiState.pendingIntentSender) {
        val sender = uiState.pendingIntentSender ?: return@LaunchedEffect
        intentSenderLauncher.launch(IntentSenderRequest.Builder(sender).build())
    }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        galleryViewModel.clearStatusMessage()
    }

    LaunchedEffect(showInfoDialog, item) {
        if (showInfoDialog) {
            detailsInfo = withContext(Dispatchers.IO) {
                GalleryRepository.loadDetails(context, item)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraBlack)
    ) {
        // Center Media Content
        if (item.isVideo) {
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        val controller = MediaController(ctx)
                        controller.setAnchorView(this)
                        setMediaController(controller)
                        setVideoURI(item.uri)
                        setOnPreparedListener { mp ->
                            mp.isLooping = true
                            start()
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .align(Alignment.Center)
            )
        } else {
            var scale by remember { mutableFloatStateOf(1f) }
            var offset by remember { mutableStateOf(Offset.Zero) }

            AsyncImage(
                model = item.uri,
                contentDescription = item.displayName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.1f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.5f
                                }
                            }
                        )
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (scale * zoom).coerceIn(1f, 5f)
                            scale = nextScale
                            offset = if (nextScale > 1f) {
                                Offset(offset.x + pan.x, offset.y + pan.y)
                            } else {
                                Offset.Zero
                            }
                        }
                    }
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
        }

        // Top Bar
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }
                Text(
                    text = item.displayName,
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(onClick = { showInfoDialog = true }) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = "Media Information",
                    tint = ProAmber
                )
            }
        }

        // Bottom Action Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(OverlayScrim)
                .navigationBarsPadding()
                .padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!item.isVideo) {
                ViewerActionButton(
                    icon = Icons.Rounded.Edit,
                    label = "Edit",
                    tint = ProAmber,
                    onClick = { onEditPhoto(item.uri) }
                )
            }
            ViewerActionButton(
                icon = Icons.Rounded.Share,
                label = "Share",
                onClick = { GalleryRepository.shareMedia(context, item) }
            )
            ViewerActionButton(
                icon = Icons.Rounded.DriveFileRenameOutline,
                label = "Rename",
                onClick = {
                    renameInput = item.displayName.substringBeforeLast('.')
                    showRenameDialog = true
                }
            )
            ViewerActionButton(
                icon = Icons.Rounded.Download,
                label = "Export",
                onClick = { galleryViewModel.exportItem(item) }
            )
            ViewerActionButton(
                icon = Icons.Rounded.Delete,
                label = "Delete",
                tint = ProRed,
                onClick = { showDeleteDialog = true }
            )
        }
    }

    // Delete Confirmation Dialog
    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete ${if (item.isVideo) "Video" else "Photo"}?") },
            text = { Text("Are you sure you want to delete \"${item.displayName}\"?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        galleryViewModel.deleteItem(item, onDeleted = onBack)
                    }
                ) {
                    Text("Delete", color = ProRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Rename Dialog
    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename File") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text("New file name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRenameDialog = false
                        galleryViewModel.renameItem(item, renameInput)
                    }
                ) {
                    Text("Rename", color = ProAmber, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Media Info Dialog
    if (showInfoDialog) {
        val info = detailsInfo
        AlertDialog(
            onDismissRequest = { showInfoDialog = false },
            title = { Text(if (item.isVideo) "Video Information" else "Image Information") },
            text = {
                if (info == null) {
                    Text("Loading details...")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        InfoRow("Name", info.fileName)
                        InfoRow("Type", info.mediaType)
                        InfoRow("Resolution", info.resolution)
                        InfoRow("Size", info.fileSize)
                        InfoRow("Date", info.dateFormatted)
                        if (info.locationPath.isNotBlank()) InfoRow("Folder", info.locationPath)
                        info.durationFormatted?.let { InfoRow("Duration", it) }
                        info.bitrate?.let { InfoRow("Bitrate", it) }
                        info.cameraModel?.let { InfoRow("Camera", it) }
                        info.iso?.let { InfoRow("ISO", it) }
                        info.exposureTime?.let { InfoRow("Shutter", it) }
                        info.aperture?.let { InfoRow("Aperture", it) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showInfoDialog = false }) {
                    Text("Close", color = ProAmber)
                }
            }
        )
    }
}

@Composable
private fun ViewerActionButton(
    icon: ImageVector,
    label: String,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = TextSecondary,
            fontSize = 12.sp,
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(
            text = value,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
    }
}
