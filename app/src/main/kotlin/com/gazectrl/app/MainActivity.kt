package com.gazectrl.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Surface as AndroidSurface
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    private var trackingState by mutableStateOf(TrackingState.Idle)
    private var trackingFrame by mutableStateOf<EyeTrackingFrame?>(null)
    private var trackingSession: EyeTrackingSession? = null
    private val calibrationStore by lazy { CalibrationStore(applicationContext) }
    private var calibrationProfile by mutableStateOf<CalibrationProfile?>(null)
    private var showGazeWorkspace by mutableStateOf(false)

    private val requestCameraPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                beginCameraSession()
            } else {
                trackingState = if (shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
                    TrackingState.PermissionDenied
                } else {
                    TrackingState.PermissionBlocked
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        calibrationProfile = calibrationStore.load()
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme(),
            ) {
                if (showGazeWorkspace && trackingState == TrackingState.Requested) {
                    GazeWorkspace(
                        frame = trackingFrame,
                        profile = calibrationProfile,
                        onProfile = { profile ->
                            calibrationProfile = profile
                            calibrationStore.save(profile)
                        },
                        onExit = { showGazeWorkspace = false },
                    )
                } else {
                    PrototypeScreen(
                        state = trackingState,
                        frame = trackingFrame,
                        onAction = ::handleTrackingAction,
                        onOpenGaze = { showGazeWorkspace = true },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if ((trackingState == TrackingState.PermissionBlocked ||
                trackingState == TrackingState.PermissionDenied) && hasCameraPermission()
        ) {
            trackingState = TrackingState.Idle
        }
    }

    override fun onStop() {
        if (trackingState == TrackingState.Requested) {
            endCameraSession(TrackingState.Idle)
        }
        super.onStop()
    }

    private fun handleTrackingAction() {
        when (trackingState) {
            TrackingState.Idle, TrackingState.PermissionDenied, TrackingState.CameraUnavailable -> startTracking()
            TrackingState.Requested -> endCameraSession(TrackingState.Idle)
            TrackingState.PermissionBlocked -> openAppSettings()
            TrackingState.RequestingPermission -> Unit
        }
    }

    private fun startTracking() {
        if (hasCameraPermission()) {
            beginCameraSession()
        } else {
            trackingState = TrackingState.RequestingPermission
            requestCameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun beginCameraSession() {
        if (trackingSession != null) return
        trackingState = TrackingState.Requested
        val session = EyeTrackingSession(
            context = this,
            rotation = window.decorView.display?.rotation ?: AndroidSurface.ROTATION_0,
            onFrame = { trackingFrame = it },
            onError = { endCameraSession(TrackingState.CameraUnavailable) },
        )
        trackingSession = session
        session.start(this)
    }

    private fun endCameraSession(next: TrackingState) {
        trackingSession?.close()
        trackingSession = null
        trackingFrame = null
        showGazeWorkspace = false
        trackingState = next
    }

    private fun hasCameraPermission(): Boolean =
        checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun openAppSettings() {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
        )
    }
}

private enum class TrackingState(val message: Int, val action: Int?) {
    Idle(R.string.tracking_idle, R.string.start_tracking),
    RequestingPermission(R.string.camera_permission_requesting, null),
    PermissionDenied(R.string.camera_permission_denied, R.string.retry_camera_permission),
    PermissionBlocked(R.string.camera_permission_blocked, R.string.open_app_settings),
    Requested(R.string.tracking_starting, R.string.stop_tracking),
    CameraUnavailable(R.string.tracking_unavailable, R.string.retry_camera_permission),
}

@Composable
private fun PrototypeScreen(
    state: TrackingState,
    frame: EyeTrackingFrame?,
    onAction: () -> Unit,
    onOpenGaze: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { heading() },
            )
            val status = when {
                state != TrackingState.Requested || frame == null -> state.message
                frame.trackingValid -> R.string.tracking_face_found
                else -> R.string.tracking_face_missing
            }
            Text(
                text = stringResource(status),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            state.action?.let { label ->
                Button(onClick = onAction) {
                    Text(text = stringResource(label))
                }
            }
            if (state == TrackingState.Requested) {
                Button(onClick = onOpenGaze) {
                    Text(text = stringResource(R.string.open_gaze_workspace))
                }
            }
            frame?.let { TrackingReadout(it) }
        }
    }
}

@Composable
private fun TrackingReadout(frame: EyeTrackingFrame) {
    val face = frame.face ?: return
    EyeReadout(stringResource(R.string.left_eye), face.leftEye)
    EyeReadout(stringResource(R.string.right_eye), face.rightEye)

    // MediaPipe's transform is column-major. The third column is the face's local Z axis.
    val pose = face.transform
    Text(
        text = stringResource(R.string.head_pose_axis, pose[8], pose[9], pose[10]),
        style = MaterialTheme.typography.bodyMedium,
    )
    Text(
        text = stringResource(R.string.camera_frame, frame.imageWidth, frame.imageHeight, frame.timestampMs),
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun EyeReadout(label: String, eye: TrackedEye) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.eye_blink_score, label, eye.blinkScore),
            style = MaterialTheme.typography.titleMedium,
        )
        LinearProgressIndicator(progress = { eye.blinkScore })
        Text(
            text = stringResource(R.string.eye_iris_position, eye.iris.x, eye.iris.y),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
