package com.procam.studio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.procam.studio.navigation.AppNavigation
import com.procam.studio.ui.theme.ProCamStudioTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ProCamStudioTheme {
                AppNavigation()
            }
        }
    }
}
