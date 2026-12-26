package com.procam.studio.ui.collage

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.procam.studio.collage.CollageAspect
import com.procam.studio.collage.CollageGenerator
import com.procam.studio.collage.CollageLayout
import com.procam.studio.ui.theme.CameraBlack
import com.procam.studio.ui.theme.ProAmber
import com.procam.studio.ui.theme.SurfaceDark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun CollageMakerScreen(
    onBack: () -> Unit,
    onSaved: (Uri) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val slotUris = remember { mutableStateListOf<Uri?>(null, null, null, null) }
    var selectedLayout by remember { mutableStateOf(CollageLayout.FOUR_GRID) }
    var selectedAspect by remember { mutableStateOf(CollageAspect.SQUARE) }
    var spacingFrac by remember { mutableFloatStateOf(0.35f) }
    var cornerFrac by remember { mutableFloatStateOf(0.25f) }
    var frameColor by remember { mutableStateOf(Color.White) }
    var pendingSlotIndex by remember { mutableIntStateOf(0) }
    var isSaving by remember { mutableStateOf(false) }

    val framePalette = remember {
        listOf(
            Color.White,
            Color.Black,
            ProAmber,
            Color(0xFFF6EFE2),
            Color(0xFFE57373),
            Color(0xFF4FC3F7)
        )
    }

    val multiPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { picked ->
        if (picked.isNotEmpty()) {
            picked.take(4).forEachIndexed { idx, uri ->
                slotUris[idx] = uri
            }
            selectedLayout = when (picked.size) {
                2 -> CollageLayout.TWO_VERTICAL
                3 -> CollageLayout.THREE_TOP_BIG
                else -> CollageLayout.FOUR_GRID
            }
        }
    }

    val singleSlotLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null && pendingSlotIndex in slotUris.indices) {
            slotUris[pendingSlotIndex] = uri
        }
    }

    val hasAnyPhoto = (0 until selectedLayout.slotCount).any { slotUris[it] != null }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraBlack)
    ) {
        // Top App Bar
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
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    text = "Collage Maker",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { multiPickerLauncher.launch("image/*") },
                    enabled = !isSaving
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Pick Multiple Photos", tint = ProAmber)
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
                        enabled = hasAnyPhoto,
                        onClick = {
                            scope.launch {
                                isSaving = true
                                val savedUri = withContext(Dispatchers.IO) {
                                    CollageGenerator.createAndSaveCollage(
                                        context = context,
                                        uris = slotUris.toList(),
                                        layout = selectedLayout,
                                        aspect = selectedAspect,
                                        spacingPxFraction = spacingFrac,
                                        cornerRadiusFraction = cornerFrac,
                                        backgroundColorArgb = frameColor.toArgb()
                                    )
                                }
                                isSaving = false
                                if (savedUri != null) {
                                    Toast.makeText(context, "Collage saved to Gallery!", Toast.LENGTH_SHORT).show()
                                    onSaved(savedUri)
                                } else {
                                    Toast.makeText(context, "Failed to save collage", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Save Collage",
                            tint = if (hasAnyPhoto) Color(0xFF00E676) else Color.White.copy(alpha = 0.3f)
                        )
                    }
                }
            }
        }

        // Live Interactive Collage Canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            val ratio = selectedAspect.widthRatio / selectedAspect.heightRatio
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(ratio)
                    .background(frameColor)
            ) {
                val canvasW = maxWidth
                val canvasH = maxHeight
                val gapDp = (spacingFrac * 10f).dp
                val cornerDp = (cornerFrac * 24f).dp

                selectedLayout.slots.forEachIndexed { idx, slot ->
                    val slotW = canvasW * (slot.right - slot.left) - gapDp * 2
                    val slotH = canvasH * (slot.bottom - slot.top) - gapDp * 2
                    val slotX = canvasW * slot.left + gapDp
                    val slotY = canvasH * slot.top + gapDp
                    val uri = slotUris[idx]

                    Box(
                        modifier = Modifier
                            .offset(x = slotX, y = slotY)
                            .width(slotW.coerceAtLeast(1.dp))
                            .height(slotH.coerceAtLeast(1.dp))
                            .clip(RoundedCornerShape(cornerDp))
                            .background(Color(0xFF1F232B))
                            .clickable {
                                pendingSlotIndex = idx
                                singleSlotLauncher.launch("image/*")
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (uri != null) {
                            AsyncImage(
                                model = uri,
                                contentDescription = "Slot ${idx + 1}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Rounded.AddPhotoAlternate,
                                    contentDescription = "Add Photo",
                                    tint = ProAmber,
                                    modifier = Modifier.size(28.dp)
                                )
                                Text(
                                    text = "Tap +",
                                    color = Color.White.copy(alpha = 0.7f),
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom Controls Panel
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceDark)
                .navigationBarsPadding()
                .padding(vertical = 10.dp)
        ) {
            // Layout Selector
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CollageLayout.entries.forEach { layout ->
                    val active = selectedLayout == layout
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) ProAmber else Color.White.copy(alpha = 0.12f))
                            .clickable { selectedLayout = layout }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = layout.label,
                            color = if (active) CameraBlack else Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Aspect Ratio & Frame Color Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CollageAspect.entries.forEach { asp ->
                        val active = selectedAspect == asp
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) ProAmber else Color.White.copy(alpha = 0.1f))
                                .clickable { selectedAspect = asp }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = asp.label,
                                color = if (active) CameraBlack else Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    framePalette.forEach { color ->
                        val active = frameColor == color
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(color)
                                .border(
                                    width = if (active) 2.5.dp else 1.dp,
                                    color = if (active) ProAmber else Color.Gray,
                                    shape = CircleShape
                                )
                                .clickable { frameColor = color }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Spacing & Corners Sliders
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Gap", color = ProAmber, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(48.dp))
                Slider(
                    value = spacingFrac,
                    onValueChange = { spacingFrac = it },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(thumbColor = ProAmber, activeTrackColor = ProAmber),
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Round", color = ProAmber, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(48.dp))
                Slider(
                    value = cornerFrac,
                    onValueChange = { cornerFrac = it },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(thumbColor = ProAmber, activeTrackColor = ProAmber),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
