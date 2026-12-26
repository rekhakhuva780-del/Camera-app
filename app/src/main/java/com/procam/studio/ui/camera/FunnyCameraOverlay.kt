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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.procam.studio.camera.FunnyEffect
import com.procam.studio.ui.theme.CameraBlack
import com.procam.studio.ui.theme.ProAmber
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun FunnyViewfinderOverlay(
    effect: FunnyEffect,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        when (effect) {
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

                    // Party Hat
                    val hat = Path().apply {
                        moveTo(cx, cy - faceW * 1.05f)
                        lineTo(cx - faceW * 0.42f, cy - faceW * 0.38f)
                        lineTo(cx + faceW * 0.42f, cy - faceW * 0.38f)
                        close()
                    }
                    drawPath(hat, color = Color(0xEEFF4081))
                    drawCircle(Color(0xFFFFC107), radius = faceW * 0.09f, center = Offset(cx, cy - faceW * 1.05f))

                    // Sunglasses
                    val lensW = faceW * 0.42f
                    val lensH = faceW * 0.22f
                    val leftPos = Offset(cx - lensW - faceW * 0.05f, cy - lensH / 2f)
                    val rightPos = Offset(cx + faceW * 0.05f, cy - lensH / 2f)
                    drawRoundRect(Color(0xEE121216), leftPos, Size(lensW, lensH), CornerRadius(24f, 24f))
                    drawRoundRect(Color(0xEE121216), rightPos, Size(lensW, lensH), CornerRadius(24f, 24f))
                    drawRoundRect(ProAmber, leftPos, Size(lensW, lensH), CornerRadius(24f, 24f), style = Stroke(4.dp.toPx()))
                    drawRoundRect(ProAmber, rightPos, Size(lensW, lensH), CornerRadius(24f, 24f), style = Stroke(4.dp.toPx()))
                    drawLine(ProAmber, Offset(leftPos.x + lensW, cy), Offset(rightPos.x, cy), strokeWidth = 4.dp.toPx())

                    // Mustache
                    val mY = cy + faceW * 0.34f
                    drawOval(
                        color = Color(0xEE261A12),
                        topLeft = Offset(cx - faceW * 0.34f, mY - faceW * 0.09f),
                        size = Size(faceW * 0.36f, faceW * 0.18f)
                    )
                    drawOval(
                        color = Color(0xEE261A12),
                        topLeft = Offset(cx - faceW * 0.02f, mY - faceW * 0.09f),
                        size = Size(faceW * 0.36f, faceW * 0.18f)
                    )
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
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x2200E676))
                )
            }

            FunnyEffect.COMIC -> Unit
        }
    }
}

@Composable
fun FunnyEffectsBar(
    selectedEffect: FunnyEffect,
    intensity: Float,
    onSelectEffect: (FunnyEffect) -> Unit,
    onIntensityChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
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
}
