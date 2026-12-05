package com.gazectrl.app

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal enum class CrossAppStatus { Idle, Starting, Active, Stopping, Failed }

internal object CrossAppTracking {
    var status by mutableStateOf(CrossAppStatus.Idle)
        private set
    var accessibility by mutableStateOf<GazeAccessibilityService?>(null)
        private set
    var profile: CalibrationProfile? = null
        private set
    private var afterStop = CrossAppStatus.Idle

    fun connect(service: GazeAccessibilityService) {
        accessibility = service
    }

    fun disconnect(service: GazeAccessibilityService) {
        if (accessibility !== service) return
        accessibility = null
        if (profile != null) stop(service, failed = true)
    }

    fun start(context: Context, calibration: CalibrationProfile) {
        if (accessibility == null || status == CrossAppStatus.Stopping || profile != null) return
        profile = calibration
        status = CrossAppStatus.Starting
        try {
            context.startForegroundService(Intent(context, CrossAppCameraService::class.java))
        } catch (_: IllegalStateException) {
            profile = null
            status = CrossAppStatus.Failed
        } catch (_: SecurityException) {
            profile = null
            status = CrossAppStatus.Failed
        }
    }

    fun ready() {
        if (profile != null) status = CrossAppStatus.Active
    }

    fun stop(context: Context, failed: Boolean = false) {
        if (status == CrossAppStatus.Stopping) return
        afterStop = if (failed) CrossAppStatus.Failed else CrossAppStatus.Idle
        profile = null
        accessibility?.hideOverlay()
        status = CrossAppStatus.Stopping
        if (!context.stopService(Intent(context, CrossAppCameraService::class.java))) stopped()
    }

    fun stopped() {
        accessibility?.hideOverlay()
        profile = null
        status = if (status == CrossAppStatus.Stopping) afterStop else CrossAppStatus.Failed
    }
}
