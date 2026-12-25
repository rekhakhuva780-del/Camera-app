package com.procam.studio.settings

import android.content.Context
import android.os.Environment
import android.os.StatFs
import com.procam.studio.camera.CameraLens
import com.procam.studio.camera.GridMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class SaveLocationOption(val label: String, val photoPath: String, val videoPath: String) {
    PICTURES_PROCAM("Pictures / ProCamStudio", "Pictures/ProCamStudio", "Movies/ProCamStudio"),
    DCIM_PROCAM("DCIM / ProCamStudio", "DCIM/ProCamStudio", "DCIM/ProCamStudio"),
    DCIM_CAMERA("DCIM / Camera", "DCIM/Camera", "DCIM/Camera")
}

enum class PhotoFormatOption(val label: String, val extension: String, val mimeType: String) {
    JPEG("JPEG (.jpg)", "jpg", "image/jpeg"),
    PNG("PNG (.png)", "png", "image/png"),
    WEBP("WebP (.webp)", "webp", "image/webp")
}

enum class ImageQualityOption(val label: String, val qualityPercent: Int) {
    HIGH("High (95%)", 95),
    STANDARD("Standard (85%)", 85),
    COMPACT("Compact (75%)", 75)
}

enum class AppThemeOption(val label: String) {
    DARK_DSLR("Dark DSLR"),
    AMOLED("AMOLED Black"),
    LIGHT("Light")
}

data class AppSettings(
    val saveLocation: SaveLocationOption = SaveLocationOption.PICTURES_PROCAM,
    val photoFormat: PhotoFormatOption = PhotoFormatOption.JPEG,
    val imageQuality: ImageQualityOption = ImageQualityOption.HIGH,
    val defaultCamera: CameraLens = CameraLens.BACK,
    val volumeButtonShutter: Boolean = true,
    val gridMode: GridMode = GridMode.OFF,
    val shutterSoundEnabled: Boolean = true,
    val locationTaggingEnabled: Boolean = false,
    val appTheme: AppThemeOption = AppThemeOption.DARK_DSLR
)

data class StorageStats(
    val totalBytes: Long,
    val availableBytes: Long,
    val usedBytes: Long,
    val usedFraction: Float
) {
    fun formatGb(bytes: Long): String {
        val gb = bytes / (1024.0 * 1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f GB", gb)
    }
}

class SettingsRepository private constructor(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun loadSettings(): AppSettings {
        return AppSettings(
            saveLocation = enumValueOfOrDefault(prefs.getString(KEY_SAVE_LOC, null), SaveLocationOption.PICTURES_PROCAM),
            photoFormat = enumValueOfOrDefault(prefs.getString(KEY_PHOTO_FORMAT, null), PhotoFormatOption.JPEG),
            imageQuality = enumValueOfOrDefault(prefs.getString(KEY_IMAGE_QUALITY, null), ImageQualityOption.HIGH),
            defaultCamera = enumValueOfOrDefault(prefs.getString(KEY_DEFAULT_CAM, null), CameraLens.BACK),
            volumeButtonShutter = prefs.getBoolean(KEY_VOLUME_SHUTTER, true),
            gridMode = enumValueOfOrDefault(prefs.getString(KEY_GRID_MODE, null), GridMode.OFF),
            shutterSoundEnabled = prefs.getBoolean(KEY_SHUTTER_SOUND, true),
            locationTaggingEnabled = prefs.getBoolean(KEY_LOCATION_TAG, false),
            appTheme = enumValueOfOrDefault(prefs.getString(KEY_APP_THEME, null), AppThemeOption.DARK_DSLR)
        )
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_settings.value)
        _settings.value = updated
        save(updated)
    }

    fun resetToDefaults() {
        val defaults = AppSettings()
        _settings.value = defaults
        save(defaults)
    }

    private fun save(s: AppSettings) {
        prefs.edit()
            .putString(KEY_SAVE_LOC, s.saveLocation.name)
            .putString(KEY_PHOTO_FORMAT, s.photoFormat.name)
            .putString(KEY_IMAGE_QUALITY, s.imageQuality.name)
            .putString(KEY_DEFAULT_CAM, s.defaultCamera.name)
            .putBoolean(KEY_VOLUME_SHUTTER, s.volumeButtonShutter)
            .putString(KEY_GRID_MODE, s.gridMode.name)
            .putBoolean(KEY_SHUTTER_SOUND, s.shutterSoundEnabled)
            .putBoolean(KEY_LOCATION_TAG, s.locationTaggingEnabled)
            .putString(KEY_APP_THEME, s.appTheme.name)
            .apply()
    }

    fun readStorageStats(): StorageStats {
        return try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val total = stat.totalBytes.coerceAtLeast(1L)
            val available = stat.availableBytes.coerceIn(0L, total)
            val used = (total - available).coerceAtLeast(0L)
            StorageStats(
                totalBytes = total,
                availableBytes = available,
                usedBytes = used,
                usedFraction = (used.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            )
        } catch (_: Exception) {
            StorageStats(1L, 0L, 0L, 0f)
        }
    }

    private inline fun <reified T : Enum<T>> enumValueOfOrDefault(name: String?, default: T): T {
        if (name == null) return default
        return try {
            enumValueOf<T>(name)
        } catch (_: Exception) {
            default
        }
    }

    companion object {
        private const val PREFS_NAME = "procam_studio_settings"
        private const val KEY_SAVE_LOC = "save_location"
        private const val KEY_PHOTO_FORMAT = "photo_format"
        private const val KEY_IMAGE_QUALITY = "image_quality"
        private const val KEY_DEFAULT_CAM = "default_camera"
        private const val KEY_VOLUME_SHUTTER = "volume_shutter"
        private const val KEY_GRID_MODE = "grid_mode"
        private const val KEY_SHUTTER_SOUND = "shutter_sound"
        private const val KEY_LOCATION_TAG = "location_tagging"
        private const val KEY_APP_THEME = "app_theme"

        @Volatile
        private var instance: SettingsRepository? = null

        fun getInstance(context: Context): SettingsRepository {
            return instance ?: synchronized(this) {
                instance ?: SettingsRepository(context).also { instance = it }
            }
        }
    }
}
