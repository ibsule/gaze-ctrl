package com.gazectrl.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
internal fun GazeWorkspace(
    frame: EyeTrackingFrame?,
    profile: CalibrationProfile?,
    onProfile: (CalibrationProfile) -> Boolean,
    onExit: () -> Unit,
) {
    BackHandler(onBack = onExit)
    val density = LocalDensity.current.density.toDouble()
    var boardSize by remember { mutableStateOf(IntSize.Zero) }
    val aspect = if (boardSize.height > 0) boardSize.width.toDouble() / boardSize.height else 0.0
    val activeProfile = profile?.takeIf { it.fitsViewport(aspect) }
    val pointer = remember { GazePointer() }
    var cursor by remember { mutableStateOf<CursorReading?>(null) }
    var calibration by remember { mutableStateOf<CalibrationRun?>(null) }
    var validation by remember { mutableStateOf<ValidationRun?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var message by remember { mutableIntStateOf(0) }
    var results by remember { mutableStateOf<List<TargetResult>?>(null) }

    LaunchedEffect(boardSize) {
        pointer.reset()
        cursor = null
        if (calibration?.size?.let { it != boardSize } == true) calibration = null
        if (validation?.size?.let { it != boardSize } == true) validation = null
    }

    LaunchedEffect(frame?.timestampMs, boardSize) {
        val current = frame ?: return@LaunchedEffect
        val features = current.face?.gazeFeatures()
        val fitting = calibration
        if (fitting != null) {
            if (fitting.add(current.timestampMs, features)) {
                progress = fitting.samples.size
                if (fitting.target == null) {
                    calibration = null
                    val fitted = CalibrationProfile.fit(fitting.samples, aspect)
                    message = when {
                        fitted == null -> R.string.calibration_retry
                        onProfile(fitted) -> R.string.calibration_ready
                        else -> R.string.calibration_session_only
                    }
                }
            }
            return@LaunchedEffect
        }

        if (features == null || activeProfile == null) {
            pointer.reset()
            cursor = null
            validation?.window?.accept(current.timestampMs, usable = false)
            return@LaunchedEffect
        }
        val reading = pointer.update(
            activeProfile.predict(features), boardSize.width.toDouble(), boardSize.height.toDouble(), density,
        )
        cursor = reading
        val checking = validation ?: return@LaunchedEffect
        if (checking.add(current.timestampMs, reading, density) && checking.target == null) {
            results = checking.results.toList()
            validation = null
        }
    }

    LaunchedEffect(frame?.timestampMs) {
        delay(650)
        pointer.reset()
        cursor = null
    }

    val calibrationTarget = calibration?.target
    val validationTarget = validation?.target
    val checking = calibration != null || validation != null
    val status = when {
        calibrationTarget != null && frame?.face == null -> R.string.gaze_face_missing
        calibrationTarget != null -> R.string.calibration_watch_target
        validationTarget != null && frame?.face == null -> R.string.gaze_face_missing
        validationTarget != null -> R.string.validation_watch_target
        message != 0 -> message
        activeProfile != null -> R.string.calibration_ready
        else -> R.string.calibration_needed
    }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.gaze_workspace_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                TextButton(onClick = onExit) { Text(stringResource(R.string.back_to_tracking)) }
            }
            Text(
                text = when (status) {
                    R.string.calibration_watch_target ->
                        stringResource(status, progress / CALIBRATION_SAMPLES + 1, calibrationPoints.size)
                    R.string.validation_watch_target -> stringResource(status, validationTarget!!.id)
                    else -> stringResource(status)
                },
                modifier = Modifier.heightIn(min = 52.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            GazeBoard(
                modifier = Modifier.weight(1f).fillMaxWidth().onSizeChanged { boardSize = it },
                calibrationPoint = calibrationTarget,
                requestedId = validationTarget?.id,
                cursor = cursor,
                showTargets = activeProfile != null && calibration == null,
            )
            LinearProgressIndicator(
                progress = { if (calibration != null) progress.toFloat() / (calibrationPoints.size * CALIBRATION_SAMPLES) else 0f },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (checking) {
                            calibration = null
                            validation = null
                            pointer.reset()
                            cursor = null
                        } else {
                            progress = 0
                            message = 0
                            calibration = CalibrationRun(boardSize)
                            cursor = null
                        }
                    },
                    enabled = boardSize.width > 0 && boardSize.height > 0,
                ) {
                    Text(stringResource(if (checking) R.string.cancel_calibration else R.string.calibrate_gaze))
                }
                OutlinedButton(
                    onClick = {
                        message = 0
                        validation = ValidationRun(boardSize)
                    },
                    enabled = activeProfile != null && !checking,
                ) {
                    Text(stringResource(R.string.check_gaze_accuracy))
                }
            }
        }
    }
    results?.let { report ->
        AlertDialog(
            onDismissRequest = { results = null },
            title = { Text(stringResource(R.string.validation_results)) },
            text = {
                Column {
                    report.forEach { result ->
                        val highlight = result.highlight?.let { stringResource(R.string.target_number, it) }
                            ?: stringResource(R.string.validation_no_highlight)
                        Text(stringResource(R.string.validation_row, result.target, result.meanErrorDp, highlight))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { results = null }) { Text(stringResource(R.string.close_results)) }
            },
        )
    }
}

@Composable
private fun GazeBoard(
    modifier: Modifier,
    calibrationPoint: GazePoint?,
    requestedId: Int?,
    cursor: CursorReading?,
    showTargets: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.clip(RoundedCornerShape(20.dp)).background(colors.surfaceContainerLow)) {
        if (showTargets) {
            validationTargets.forEach { target ->
                val highlighted = cursor?.highlightedId == target.id
                val requested = requestedId == target.id
                Surface(
                    modifier = Modifier
                        .absoluteOffset(
                            x = maxWidth * (target.center.x - target.width / 2).toFloat(),
                            y = maxHeight * (target.center.y - target.height / 2).toFloat(),
                        )
                        .size(maxWidth * target.width.toFloat(), maxHeight * target.height.toFloat()),
                    shape = RoundedCornerShape(10.dp),
                    color = if (highlighted) colors.primaryContainer else colors.surface,
                    border = BorderStroke(
                        if (requested || highlighted) 2.dp else 1.dp,
                        when {
                            requested -> colors.tertiary
                            highlighted -> colors.primary
                            else -> colors.outlineVariant
                        },
                    ),
                ) {
                    androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.target_number, target.id), maxLines = 1)
                    }
                }
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            calibrationPoint?.let {
                val center = Offset(size.width * it.x.toFloat(), size.height * it.y.toFloat())
                drawCircle(colors.primary, 12.dp.toPx(), center, style = Stroke(2.dp.toPx()))
                drawCircle(colors.primary, 4.dp.toPx(), center)
            }
            if (showTargets && cursor != null) {
                val radius = 8.dp.toPx().coerceAtMost(size.minDimension / 2)
                val center = Offset(
                    (size.width * cursor.position.x).toFloat().coerceIn(radius, size.width - radius),
                    (size.height * cursor.position.y).toFloat().coerceIn(radius, size.height - radius),
                )
                drawCircle(colors.surface, radius, center)
                drawCircle(colors.primary, radius, center, style = Stroke(2.dp.toPx()))
                drawCircle(colors.primary, 3.dp.toPx(), center)
            }
        }
    }
}

private const val CALIBRATION_SAMPLES = 12
private const val VALIDATION_SAMPLES = 8

private class CalibrationRun(val size: IntSize) {
    val samples = mutableListOf<CalibrationSample>()
    val target get() = calibrationPoints.getOrNull(samples.size / CALIBRATION_SAMPLES)
    private var window = FixationWindow()

    fun add(timestampMs: Long, features: GazeFeatures?): Boolean {
        val point = target ?: return false
        if (!window.accept(timestampMs, features != null) || features == null) return false
        samples.add(CalibrationSample(features, point))
        if (window.acceptedSamples == CALIBRATION_SAMPLES) window = FixationWindow()
        return true
    }
}

private data class TargetResult(val target: Int, val meanErrorDp: Double, val highlight: Int?)

private class ValidationRun(val size: IntSize) {
    val results = mutableListOf<TargetResult>()
    val target get() = validationTargets.getOrNull(results.size)
    var window = FixationWindow()
        private set
    private val readings = mutableListOf<CursorReading>()

    fun add(timestampMs: Long, reading: CursorReading, density: Double): Boolean {
        val current = target ?: return false
        if (!window.accept(timestampMs, usable = true)) return false
        readings.add(reading)
        if (readings.size < VALIDATION_SAMPLES) return false

        val meanErrorDp = readings.map {
            it.raw.distanceTo(current.center, size.width.toDouble(), size.height.toDouble()) / density
        }.average()
        val majority = readings.groupingBy { it.highlightedId }.eachCount()
            .entries.firstOrNull { it.value > readings.size / 2 }?.key
        results.add(TargetResult(current.id, meanErrorDp, majority))
        readings.clear()
        window = FixationWindow()
        return true
    }
}
