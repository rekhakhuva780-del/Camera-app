package com.procam.studio

import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.procam.studio.navigation.AppNavigation
import com.procam.studio.settings.SettingsRepository
import com.procam.studio.ui.theme.ProCamStudioTheme
import com.procam.studio.util.ShutterEvents

class MainActivity : ComponentActivity() {

    private lateinit var settingsRepo: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settingsRepo = SettingsRepository.getInstance(applicationContext)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        setContent {
            val appSettings by settingsRepo.settings.collectAsState()
            ProCamStudioTheme(themeOption = appSettings.appTheme) {
                AppNavigation()
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if ((keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) &&
            ShutterEvents.isCameraScreenActive &&
            settingsRepo.settings.value.volumeButtonShutter
        ) {
            if (event?.repeatCount == 0) {
                ShutterEvents.emitVolumeShutter()
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
