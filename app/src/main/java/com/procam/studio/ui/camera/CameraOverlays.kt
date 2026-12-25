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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.procam.studio.camera.GridMode
import com.procam.studio.camera.ProControlTab
import com.procam.studio.camera.ProHardwareCapabilities
import com.procam.studio.camera.ProManualSettings
import com.procam.studio.camera.WhiteBalanceMode
import com.procam.studio.camera.formatShutterSpeed
import com.procam.studio.ui.theme.CameraBlack
import com.procam.studio.ui.theme.ProAmber
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.exp

@Composable
fun GridOverlay(
    gridMode: GridMode,
    modifier: Modifier = Modifier
) {
    if (gridMode == GridMode.OFF) return
    val divisions = if (gridMode == GridMode.GRID_3X3) 3 else 4

    Canvas(modifier = modifier.fillMaxSize()) {
        val stroke = 1.dp.toPx()
        val color = Color.White.copy(alpha = 0.45f)
        for (i in 1 until divisions) {
            val x = size.width * i / divisions
            val y = size.height * i / divisions
            drawLine(color, Offset(x, 0f), Offset(x, size.height), stroke)
            drawLine(color, Offset(0f, y), Offset(size.width, y), stroke)
        }
    }
}

@Composable
fun LevelIndicatorOverlay(
    rollDegrees: Float,
    modifier: Modifier = Modifier
) {
    val normalized = ((rollDegrees + 180f) % 90f)
    val distanceToLevel = minOf(abs(rollDegrees % 90f), 90f - abs(rollDegrees % 90f))
    val isLevel = distanceToLevel <= 1.8f
    val lineColor = if (isLevel) Color(0xFF4CAF50) else ProAmber

    Canvas(modifier = modifier.fillMaxSize()) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val halfLength = 54.dp.toPx()
        val gap = 14.dp.toPx()
        val stroke = 2.dp.toPx()

        // Fixed horizontal reference ticks
        drawLine(
            color = Color.White.copy(alpha = 0.55f),
            start = Offset(center.x - halfLength - 18.dp.toPx(), center.y),
            end = Offset(center.x - halfLength - 6.dp.toPx(), center.y),
            strokeWidth = stroke
        )
        drawLine(
            color = Color.White.copy(alpha = 0.55f),
            start = Offset(center.x + halfLength + 6.dp.toPx(), center.y),
            end = Offset(center.x + halfLength + 18.dp.toPx(), center.y),
            strokeWidth = stroke
        )

        // Rotating live tilt bar
        rotate(degrees = -rollDegrees, pivot = center) {
            drawLine(
                color = lineColor,
                start = Offset(center.x - halfLength, center.y),
                end = Offset(center.x - gap, center.y),
                strokeWidth = if (isLevel) 3.dp.toPx() else stroke
            )
            drawLine(
                color = lineColor,
                start = Offset(center.x + gap, center.y),
                end = Offset(center.x + halfLength, center.y),
                strokeWidth = if (isLevel) 3.dp.toPx() else stroke
            )
        }
        // Keep normalized referenced so compiler stays clean
        if (normalized < -999f) Unit
    }
}

@Composable
fun TimerCountdownOverlay(
    secondsRemaining: Int,
    modifier: Modifier = Modifier
) {
    if (secondsRemaining <= 0) return
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = secondsRemaining.toString(),
            color = ProAmber,
            fontSize = 96.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun ProControlsPanel(
    capabilities: ProHardwareCapabilities,
    settings: ProManualSettings,
    selectedTab: ProControlTab,
    onSelectTab: (ProControlTab) -> Unit,
    onEvChange: (Int) -> Unit,
    onIsoChange: (Int?) -> Unit,
    onShutterChange: (Long?) -> Unit,
    onFocusChange: (Float?) -> Unit,
    onWhiteBalanceChange: (WhiteBalanceMode) -> Unit,
    onToggleRaw: () -> Unit,
    onResetAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val availableTabs = buildList {
        if (capabilities.isExposureCompSupported) add(ProControlTab.EV)
        if (capabilities.isIsoSupported) add(ProControlTab.ISO)
        if (capabilities.isShutterSpeedSupported) add(ProControlTab.SHUTTER)
        if (capabilities.isManualFocusSupported) add(ProControlTab.FOCUS)
        if (capabilities.supportedWhiteBalances.size > 1) add(ProControlTab.WB)
    }

    if (availableTabs.isEmpty() && !capabilities.isRawSupported) return

    val activeTab = if (selectedTab in availableTabs) selectedTab else availableTabs.firstOrNull()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.78f))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        // Active Slider / Selector Row
        if (activeTab != null) {
            when (activeTab) {
                ProControlTab.EV -> {
                    val evValue = settings.evIndex * capabilities.evStep
                    ProSliderRow(
                        title = "EV",
                        valueText = String.format(Locale.US, "%+.1f", evValue),
                        isAuto = settings.evIndex == 0,
                        value = settings.evIndex.toFloat(),
                        valueRange = capabilities.minEvIndex.toFloat()..capabilities.maxEvIndex.toFloat(),
                        onValueChange = { onEvChange(it.toInt()) },
                        onResetAuto = { onEvChange(0) }
                    )
                }

                ProControlTab.ISO -> {
                    val isoFloat = (settings.manualIso ?: capabilities.minIso).toFloat()
                    ProSliderRow(
                        title = "ISO",
                        valueText = settings.manualIso?.toString() ?: "AUTO",
                        isAuto = settings.manualIso == null,
                        value = isoFloat,
                        valueRange = capabilities.minIso.toFloat()..capabilities.maxIso.toFloat(),
                        onValueChange = { onIsoChange(it.toInt()) },
                        onResetAuto = { onIsoChange(null) }
                    )
                }

                ProControlTab.SHUTTER -> {
                    // Logarithmic scale for smooth DSLR shutter speed control
                    val minNs = capabilities.minExposureTimeNs.coerceAtLeast(100_000L)
                    val maxNs = capabilities.maxExposureTimeNs.coerceAtMost(2_000_000_000L).coerceAtLeast(minNs + 1L)
                    val logMin = ln(minNs.toDouble()).toFloat()
                    val logMax = ln(maxNs.toDouble()).toFloat()
                    val currentLog = settings.manualShutterNs?.let {
                        ln(it.coerceIn(minNs, maxNs).toDouble()).toFloat()
                    } ?: ((logMin + logMax) / 2f)

                    ProSliderRow(
                        title = "SHUTTER",
                        valueText = formatShutterSpeed(settings.manualShutterNs),
                        isAuto = settings.manualShutterNs == null,
                        value = currentLog,
                        valueRange = logMin..logMax,
                        onValueChange = { onShutterChange(exp(it.toDouble()).toLong()) },
                        onResetAuto = { onShutterChange(null) }
                    )
                }

                ProControlTab.FOCUS -> {
                    val maxDist = capabilities.minFocusDistance.coerceAtLeast(0.1f)
                    val currentFocus = settings.manualFocusDistance ?: 0f
                    val focusText = if (settings.manualFocusDistance == null) {
                        "AF"
                    } else {
                        String.format(Locale.US, "%.1f D", currentFocus)
                    }

                    ProSliderRow(
                        title = "FOCUS",
                        valueText = focusText,
                        isAuto = settings.manualFocusDistance == null,
                        value = currentFocus,
                        valueRange = 0f..maxDist,
                        onValueChange = { onFocusChange(it) },
                        onResetAuto = { onFocusChange(null) }
                    )
                }

                ProControlTab.WB -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        capabilities.supportedWhiteBalances.forEach { wb ->
                            val selected = settings.whiteBalance == wb
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) ProAmber else Color.White.copy(alpha = 0.12f))
                                    .clickable { onWhiteBalanceChange(wb) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = wb.label,
                                    color = if (selected) CameraBlack else Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        // Pro Parameter Tabs + RAW Toggle + Reset
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            availableTabs.forEach { tab ->
                val isSelected = tab == activeTab
                val badge = when (tab) {
                    ProControlTab.EV -> if (settings.evIndex == 0) "0.0" else String.format(Locale.US, "%+.1f", settings.evIndex * capabilities.evStep)
                    ProControlTab.ISO -> settings.manualIso?.toString() ?: "AUTO"
                    ProControlTab.SHUTTER -> formatShutterSpeed(settings.manualShutterNs)
                    ProControlTab.FOCUS -> if (settings.manualFocusDistance == null) "AF" else "MF"
                    ProControlTab.WB -> settings.whiteBalance.label
                }

                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) ProAmber.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f))
                        .border(
                            width = 1.dp,
                            color = if (isSelected) ProAmber else Color.White.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelectTab(tab) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = tab.label,
                        color = if (isSelected) ProAmber else Color.White.copy(alpha = 0.7f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = badge,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (capabilities.isRawSupported) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (settings.isRawEnabled) ProAmber else Color.White.copy(alpha = 0.08f))
                        .border(
                            width = 1.dp,
                            color = if (settings.isRawEnabled) ProAmber else Color.White.copy(alpha = 0.25f),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable(onClick = onToggleRaw)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = "RAW",
                        color = if (settings.isRawEnabled) CameraBlack else Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.1f))
                    .clickable(onClick = onResetAll)
                    .padding(horizontal = 10.dp, vertical = 10.dp)
            ) {
                Text(
                    text = "RESET",
                    color = ProAmber,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun ProSliderRow(
    title: String,
    valueText: String,
    isAuto: Boolean,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onResetAuto: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$title: $valueText",
            color = ProAmber,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(105.dp)
        )
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = ProAmber,
                activeTrackColor = ProAmber,
                inactiveTrackColor = Color.White.copy(alpha = 0.28f)
            ),
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (isAuto) ProAmber else Color.White.copy(alpha = 0.14f))
                .clickable(onClick = onResetAuto)
                .padding(horizontal = 8.dp, vertical = 5.dp)
        ) {
            Text(
                text = "AUTO",
                color = if (isAuto) CameraBlack else Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
