package com.gazectrl.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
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

    private val requestCameraPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            trackingState = when {
                granted -> TrackingState.Requested
                shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) ->
                    TrackingState.PermissionDenied
                else -> TrackingState.PermissionBlocked
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme(),
            ) {
                PrototypeScreen(
                    state = trackingState,
                    onAction = ::handleTrackingAction,
                )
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
        super.onStop()
        if (trackingState == TrackingState.Requested) {
            trackingState = TrackingState.Idle
        }
    }

    private fun handleTrackingAction() {
        when (trackingState) {
            TrackingState.Idle, TrackingState.PermissionDenied -> startTracking()
            TrackingState.Requested -> trackingState = TrackingState.Idle
            TrackingState.PermissionBlocked -> openAppSettings()
            TrackingState.RequestingPermission -> Unit
        }
    }

    private fun startTracking() {
        if (hasCameraPermission()) {
            trackingState = TrackingState.Requested
        } else {
            trackingState = TrackingState.RequestingPermission
            requestCameraPermission.launch(Manifest.permission.CAMERA)
        }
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
    Requested(R.string.tracking_requested, R.string.stop_tracking),
}

@Composable
private fun PrototypeScreen(state: TrackingState, onAction: () -> Unit) {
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
            Text(
                text = stringResource(state.message),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            state.action?.let { label ->
                Button(onClick = onAction) {
                    Text(text = stringResource(label))
                }
            }
        }
    }
}
