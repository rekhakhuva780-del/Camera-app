package com.procam.studio.ui.camera

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.procam.studio.camera.FunnyEffect
import com.procam.studio.ui.theme.CameraBlack
import com.procam.studio.ui.theme.ProAmber
import com.procam.studio.ui.theme.ProRed
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun FunnyViewfinderOverlay(
    effect: FunnyEffect,
    memeTopText: String,
    memeBottomText: String,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        when (effect) {
            FunnyEffect.THUG_LIFE -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height * 0.44f
                    val unit = min(size.width, size.height) * 0.042f
                    val sx = cx - unit * 7f
                    val sy = cy - unit * 1.5f
                    drawRect(Color.Black, Offset(sx, sy), Size(unit * 14f, unit))
                    drawRect(Color.Black, Offset(sx + unit, sy + unit), Size(unit * 5f, unit * 2f))
                    drawRect(Color.Black, Offset(sx + unit * 8f, sy + unit), Size(unit * 5f, unit * 2f))
                    drawRect(Color.Black, Offset(sx + unit * 2f, sy + unit * 3f), Size(unit * 3f, unit))
                    drawRect(Color.Black, Offset(sx + unit * 9f, sy + unit * 3f), Size(unit * 3f, unit))
                    drawRect(Color.White, Offset(sx + unit * 2f, sy + unit), Size(unit, unit))
                    drawRect(Color.White, Offset(sx + unit * 3f, sy + unit * 2f), Size(unit, unit))
                    drawRect(Color.White, Offset(sx + unit * 9f, sy + unit), Size(unit, unit))
                    drawRect(Color.White, Offset(sx + unit * 10f, sy + unit * 2f), Size(unit, unit))
                }
                Text(
                    text = "THUG LIFE",
                    color = Color.White,
                    fontSize = 28.sp,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 36.dp)
                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                )
            }

            FunnyEffect.BREAKING_NEWS -> {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 16.dp, top = 74.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ProRed)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("● LIVE", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 18.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xE8D21212))
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text("BREAKING NEWS", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xEEF5F5F5))
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text("LEGEND SPOTTED ON CAMERA!", color = Color(0xFF141418), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }

            FunnyEffect.MEME -> {
                if (memeTopText.isNotBlank()) {
                    Text(
                        text = memeTopText,
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 74.dp, start = 16.dp, end = 16.dp)
                            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
                if (memeBottomText.isNotBlank()) {
                    Text(
                        text = memeBottomText,
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 26.dp, start = 16.dp, end = 16.dp)
                            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            }

            FunnyEffect.BIG_EYES -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val eyeY = size.height * 0.44f
                    val r = min(size.width, size.height) * 0.14f
                    val dash = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f)))
                    drawCircle(ProAmber.copy(alpha = 0.8f), r, Offset(size.width * 0.36f, eyeY), style = dash)
                    drawCircle(ProAmber.copy(alpha = 0.8f), r, Offset(size.width * 0.64f, eyeY), style = dash)
                }
            }

            FunnyEffect.WANTED -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x28C49148))
                        .border(8.dp, Color(0xFF4A2C14))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(82.dp)
                            .align(Alignment.TopCenter)
                            .background(Color(0xE8E4CDA2)),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Text(
                            text = "WANTED",
                            color = Color(0xFF4A2C14),
                            fontSize = 32.sp,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 4.sp,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .align(Alignment.BottomCenter)
                            .background(Color(0xE8E4CDA2)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "REWARD: ₹1,00,000",
                            color = Color(0xFF782814),
                            fontSize = 18.sp,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            FunnyEffect.JAIL -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val barCount = 6
                    val barWidth = size.width * 0.036f
                    val spacing = size.width / (barCount + 1)
                    for (i in 1..barCount) {
                        val left = i * spacing - barWidth / 2f
                        drawRect(Color(0xDD2A2E34), Offset(left, 0f), Size(barWidth, size.height))
                        drawRect(Color(0xAA6E7680), Offset(left + barWidth * 0.18f, 0f), Size(barWidth * 0.18f, size.height))
                    }
                    drawRect(Color(0xDD2A2E34), Offset(0f, size.height * 0.14f), Size(size.width, size.height * 0.04f))
                    drawRect(Color(0xDD2A2E34), Offset(0f, size.height * 0.82f), Size(size.width, size.height * 0.04f))
                }
            }

            FunnyEffect.PARTY -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height * 0.45f
                    val faceW = min(size.width, size.height) * 0.56f

                    val hat = Path().apply {
                        moveTo(cx, cy - faceW * 1.05f)
                        lineTo(cx - faceW * 0.42f, cy - faceW * 0.38f)
                        lineTo(cx + faceW * 0.42f, cy - faceW * 0.38f)
                        close()
                    }
                    drawPath(hat, color = Color(0xEEFF4081))
                    drawCircle(Color(0xFFFFC107), radius = faceW * 0.09f, center = Offset(cx, cy - faceW * 1.05f))

                    val lensW = faceW * 0.42f
                    val lensH = faceW * 0.22f
                    val leftPos = Offset(cx - lensW - faceW * 0.05f, cy - lensH / 2f)
                    val rightPos = Offset(cx + faceW * 0.05f, cy - lensH / 2f)
                    drawRoundRect(Color(0xEE121216), leftPos, Size(lensW, lensH), CornerRadius(24f, 24f))
                    drawRoundRect(Color(0xEE121216), rightPos, Size(lensW, lensH), CornerRadius(24f, 24f))
                    drawRoundRect(ProAmber, leftPos, Size(lensW, lensH), CornerRadius(24f, 24f), style = Stroke(4.dp.toPx()))
                    drawRoundRect(ProAmber, rightPos, Size(lensW, lensH), CornerRadius(24f, 24f), style = Stroke(4.dp.toPx()))
                    drawLine(ProAmber, Offset(leftPos.x + lensW, cy), Offset(rightPos.x, cy), strokeWidth = 4.dp.toPx())

                    val mY = cy + faceW * 0.34f
                    drawOval(Color(0xEE261A12), Offset(cx - faceW * 0.34f, mY - faceW * 0.09f), Size(faceW * 0.36f, faceW * 0.18f))
                    drawOval(Color(0xEE261A12), Offset(cx - faceW * 0.02f, mY - faceW * 0.09f), Size(faceW * 0.36f, faceW * 0.18f))
                }
            }

            FunnyEffect.MIRROR -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawLine(
                        color = ProAmber.copy(alpha = 0.8f),
                        start = Offset(size.width / 2f, 0f),
                        end = Offset(size.width / 2f, size.height),
                        strokeWidth = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 12f))
                    )
                }
            }

            FunnyEffect.BULGE, FunnyEffect.PINCH, FunnyEffect.SWIRL, FunnyEffect.WAVE -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val radius = min(size.width, size.height) * 0.34f
                    drawCircle(
                        color = ProAmber.copy(alpha = 0.65f),
                        radius = radius,
                        center = Offset(size.width / 2f, size.height / 2f),
                        style = Stroke(
                            width = 2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f))
                        )
                    )
                }
            }

            FunnyEffect.ALIEN -> {
                Box(modifier = Modifier.fillMaxSize().background(Color(0x2200E676)))
            }

            FunnyEffect.GLITCH, FunnyEffect.PIXEL_8BIT, FunnyEffect.COMIC -> Unit
        }
    }
}

@Composable
fun FunnyEffectsBar(
    selectedEffect: FunnyEffect,
    intensity: Float,
    memeTopText: String,
    memeBottomText: String,
    onSelectEffect: (FunnyEffect) -> Unit,
    onIntensityChange: (Float) -> Unit,
    onUpdateMemeText: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showMemeDialog by remember { mutableStateOf(false) }
    var draftTop by remember(memeTopText) { mutableStateOf(memeTopText) }
    var draftBottom by remember(memeBottomText) { mutableStateOf(memeBottomText) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.72f))
            .padding(vertical = 8.dp)
    ) {
        if (selectedEffect.supportsIntensity) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "FUNNY: ${(intensity * 100).roundToInt()}%",
                    color = ProAmber,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(88.dp)
                )
                Slider(
                    value = intensity,
                    onValueChange = onIntensityChange,
                    valueRange = 0.25f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = ProAmber,
                        activeTrackColor = ProAmber,
                        inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                    ),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
        }

        if (selectedEffect == FunnyEffect.MEME) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(ProAmber)
                        .clickable {
                            draftTop = memeTopText
                            draftBottom = memeBottomText
                            showMemeDialog = true
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit Meme Text",
                        tint = CameraBlack,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Apna Meme Text Likhein",
                        color = CameraBlack,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FunnyEffect.entries.forEach { effect ->
                val active = effect == selectedEffect
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) ProAmber else Color.White.copy(alpha = 0.14f))
                        .border(
                            width = 1.dp,
                            color = if (active) ProAmber else Color.White.copy(alpha = 0.25f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable { onSelectEffect(effect) }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = effect.label,
                        color = if (active) CameraBlack else Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    if (showMemeDialog) {
        AlertDialog(
            onDismissRequest = { showMemeDialog = false },
            title = { Text("Custom Meme Text") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = draftTop,
                        onValueChange = { draftTop = it },
                        label = { Text("Top Text (Hindi / English)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = draftBottom,
                        onValueChange = { draftBottom = it },
                        label = { Text("Bottom Text (Hindi / English)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onUpdateMemeText(draftTop, draftBottom)
                        showMemeDialog = false
                    }
                ) {
                    Text("Apply", color = ProAmber, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showMemeDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
