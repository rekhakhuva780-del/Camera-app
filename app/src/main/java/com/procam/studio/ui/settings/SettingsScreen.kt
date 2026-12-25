package com.procam.studio.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.procam.studio.camera.CameraLens
import com.procam.studio.camera.GridMode
import com.procam.studio.settings.AppThemeOption
import com.procam.studio.settings.ImageQualityOption
import com.procam.studio.settings.PhotoFormatOption
import com.procam.studio.settings.SaveLocationOption
import com.procam.studio.settings.SettingsRepository
import com.procam.studio.ui.theme.ProAmber
import com.procam.studio.ui.theme.ProRed

@Composable
fun SettingsScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val repo = remember { SettingsRepository.getInstance(context) }
    val settings by repo.settings.collectAsState()
    val storageStats = remember { repo.readStorageStats() }

    var showSaveLocationDialog by remember { mutableStateOf(false) }
    var showFormatDialog by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showDefaultCamDialog by remember { mutableStateOf(false) }
    var showGridDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            repo.update { it.copy(locationTaggingEnabled = true) }
            Toast.makeText(context, "Location tagging enabled", Toast.LENGTH_SHORT).show()
        } else {
            repo.update { it.copy(locationTaggingEnabled = false) }
            Toast.makeText(context, "Location permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Top App Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = "Settings",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            IconButton(onClick = { showResetDialog = true }) {
                Icon(
                    imageVector = Icons.Rounded.RestartAlt,
                    contentDescription = "Reset Settings",
                    tint = ProAmber
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
        ) {
            SectionHeader("Capture & Quality")

            SettingsValueRow(
                title = "Save Location",
                subtitle = settings.saveLocation.label,
                onClick = { showSaveLocationDialog = true }
            )
            SettingsValueRow(
                title = "Photo Format",
                subtitle = settings.photoFormat.label,
                onClick = { showFormatDialog = true }
            )
            SettingsValueRow(
                title = "Image Quality",
                subtitle = settings.imageQuality.label,
                onClick = { showQualityDialog = true }
            )
            SettingsValueRow(
                title = "Default Camera",
                subtitle = if (settings.defaultCamera == CameraLens.BACK) "Back Camera" else "Front Camera",
                onClick = { showDefaultCamDialog = true }
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            SectionHeader("Controls & Viewfinder")

            SettingsSwitchRow(
                title = "Volume Button Shutter",
                subtitle = "Press Volume Up or Down to capture photo or record video",
                checked = settings.volumeButtonShutter,
                onCheckedChange = { enabled ->
                    repo.update { it.copy(volumeButtonShutter = enabled) }
                }
            )
            SettingsValueRow(
                title = "Grid Lines",
                subtitle = settings.gridMode.label,
                onClick = { showGridDialog = true }
            )
            SettingsSwitchRow(
                title = "Shutter & Recording Sound",
                subtitle = "Play camera shutter audio feedback",
                checked = settings.shutterSoundEnabled,
                onCheckedChange = { enabled ->
                    repo.update { it.copy(shutterSoundEnabled = enabled) }
                }
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            SectionHeader("Privacy & Appearance")

            SettingsSwitchRow(
                title = "Location Tagging (GPS)",
                subtitle = "Embed GPS coordinates in photo EXIF metadata",
                checked = settings.locationTaggingEnabled,
                onCheckedChange = { wantEnable ->
                    if (!wantEnable) {
                        repo.update { it.copy(locationTaggingEnabled = false) }
                    } else {
                        val hasFine = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.ACCESS_FINE_LOCATION
                        ) == PackageManager.PERMISSION_GRANTED
                        val hasCoarse = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasFine || hasCoarse) {
                            repo.update { it.copy(locationTaggingEnabled = true) }
                        } else {
                            locationPermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    }
                }
            )
            SettingsValueRow(
                title = "App Theme",
                subtitle = settings.appTheme.label,
                onClick = { showThemeDialog = true }
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            SectionHeader("Storage Information")

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Device Internal Storage",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                    Text(
                        text = "${storageStats.formatGb(storageStats.availableBytes)} free",
                        color = ProAmber,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { storageStats.usedFraction },
                    color = ProAmber,
                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Used ${storageStats.formatGb(storageStats.usedBytes)} of${storageStats.formatGb(storageStats.totalBytes)}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            SettingsValueRow(
                title = "Reset All Settings",
                subtitle = "Restore default camera preferences",
                titleColor = ProRed,
                onClick = { showResetDialog = true }
            )
        }
    }

    if (showSaveLocationDialog) {
        OptionPickerDialog(
            title = "Save Location",
            options = SaveLocationOption.entries.map { it to it.label },
            selected = settings.saveLocation,
            onSelect = { chosen ->
                repo.update { it.copy(saveLocation = chosen) }
                showSaveLocationDialog = false
            },
            onDismiss = { showSaveLocationDialog = false }
        )
    }

    if (showFormatDialog) {
        OptionPickerDialog(
            title = "Photo Format",
            options = PhotoFormatOption.entries.map { it to it.label },
            selected = settings.photoFormat,
            onSelect = { chosen ->
                repo.update { it.copy(photoFormat = chosen) }
                showFormatDialog = false
            },
            onDismiss = { showFormatDialog = false }
        )
    }

    if (showQualityDialog) {
        OptionPickerDialog(
            title = "Image Quality",
            options = ImageQualityOption.entries.map { it to it.label },
            selected = settings.imageQuality,
            onSelect = { chosen ->
                repo.update { it.copy(imageQuality = chosen) }
                showQualityDialog = false
            },
            onDismiss = { showQualityDialog = false }
        )
    }

    if (showDefaultCamDialog) {
        OptionPickerDialog(
            title = "Default Camera",
            options = listOf(
                CameraLens.BACK to "Back Camera",
                CameraLens.FRONT to "Front Camera"
            ),
            selected = settings.defaultCamera,
            onSelect = { chosen ->
                repo.update { it.copy(defaultCamera = chosen) }
                showDefaultCamDialog = false
            },
            onDismiss = { showDefaultCamDialog = false }
        )
    }

    if (showGridDialog) {
        OptionPickerDialog(
            title = "Grid Lines",
            options = GridMode.entries.map { it to it.label },
            selected = settings.gridMode,
            onSelect = { chosen ->
                repo.update { it.copy(gridMode = chosen) }
                showGridDialog = false
            },
            onDismiss = { showGridDialog = false }
        )
    }

    if (showThemeDialog) {
        OptionPickerDialog(
            title = "App Theme",
            options = AppThemeOption.entries.map { it to it.label },
            selected = settings.appTheme,
            onSelect = { chosen ->
                repo.update { it.copy(appTheme = chosen) }
                showThemeDialog = false
            },
            onDismiss = { showThemeDialog = false }
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Reset Settings?") },
            text = { Text("All camera preferences will be restored to their default values.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        repo.resetToDefaults()
                        showResetDialog = false
                        Toast.makeText(context, "Settings reset to defaults", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text("Reset", color = ProRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text.uppercase(),
        color = ProAmber,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.2.sp,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
    )
}

@Composable
private fun SettingsValueRow(
    title: String,
    subtitle: String,
    titleColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onBackground,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = title,
            color = titleColor,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun <T> OptionPickerDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { (value, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(value) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = value == selected,
                            onClick = { onSelect(value) }
                        )
                        Text(
                            text = label,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}
