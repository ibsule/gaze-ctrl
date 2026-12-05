package com.gazectrl.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry

class CrossAppCameraService : Service(), LifecycleOwner {
    override val lifecycle = LifecycleRegistry(this)
    private var session: EyeTrackingSession? = null

    override fun onCreate() {
        super.onCreate()
        lifecycle.currentState = Lifecycle.State.CREATED
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_PAUSE) {
            CrossAppTracking.stop(this)
            return START_NOT_STICKY
        }
        if (session != null) return START_NOT_STICKY
        try {
            val notification = notification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            val profile = CrossAppTracking.profile
            val accessibility = CrossAppTracking.accessibility
            if (profile?.screen == null || accessibility == null || !accessibility.showOverlay(profile)) {
                CrossAppTracking.stop(this, failed = true)
                return START_NOT_STICKY
            }

            lifecycle.currentState = Lifecycle.State.STARTED
            val tracking = EyeTrackingSession(
                context = this,
                rotation = profile.screen.display.rotation,
                onFrame = { frame ->
                    if (CrossAppTracking.profile === profile) {
                        CrossAppTracking.ready()
                        accessibility.onCameraFrame(frame)
                    }
                },
                onError = { CrossAppTracking.stop(this, failed = true) },
            )
            session = tracking
            tracking.start(this)
        } catch (_: RuntimeException) {
            CrossAppTracking.stop(this, failed = true)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        session?.close()
        session = null
        lifecycle.currentState = Lifecycle.State.DESTROYED
        stopForeground(STOP_FOREGROUND_REMOVE)
        CrossAppTracking.stopped()
        super.onDestroy()
    }

    private fun notification(): Notification {
        val channel = NotificationChannel(CHANNEL, getString(R.string.cross_app_title), NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val pause = PendingIntent.getService(
            this, 0, Intent(this, CrossAppCameraService::class.java).setAction(ACTION_PAUSE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, CHANNEL)
            .setContentTitle(getString(R.string.cross_app_title))
            .setContentText(getString(R.string.cross_app_camera_in_use))
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, getString(R.string.cross_app_pause), pause).build())
            .build()
    }

    private companion object {
        const val CHANNEL = "cross-app-camera"
        const val NOTIFICATION_ID = 11
        const val ACTION_PAUSE = "com.gazectrl.app.PAUSE_CROSS_APP"
    }
}
