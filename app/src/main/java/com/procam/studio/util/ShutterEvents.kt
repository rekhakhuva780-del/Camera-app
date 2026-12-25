package com.procam.studio.util

import android.media.MediaActionSound
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

object ShutterEvents {
    @Volatile
    var isCameraScreenActive: Boolean = false

    private val _volumeShutterClicks = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val volumeShutterClicks: SharedFlow<Unit> = _volumeShutterClicks.asSharedFlow()

    fun emitVolumeShutter() {
        _volumeShutterClicks.tryEmit(Unit)
    }
}

class ShutterSoundPlayer {
    private val mediaActionSound: MediaActionSound? = try {
        MediaActionSound().apply {
            load(MediaActionSound.SHUTTER_CLICK)
            load(MediaActionSound.START_VIDEO_RECORDING)
            load(MediaActionSound.STOP_VIDEO_RECORDING)
        }
    } catch (_: Exception) {
        null
    }

    fun playShutter(enabled: Boolean) {
        if (!enabled) return
        try {
            mediaActionSound?.play(MediaActionSound.SHUTTER_CLICK)
        } catch (_: Exception) {
        }
    }

    fun playVideoStart(enabled: Boolean) {
        if (!enabled) return
        try {
            mediaActionSound?.play(MediaActionSound.START_VIDEO_RECORDING)
        } catch (_: Exception) {
        }
    }

    fun playVideoStop(enabled: Boolean) {
        if (!enabled) return
        try {
            mediaActionSound?.play(MediaActionSound.STOP_VIDEO_RECORDING)
        } catch (_: Exception) {
        }
    }

    fun release() {
        try {
            mediaActionSound?.release()
        } catch (_: Exception) {
        }
    }
}
