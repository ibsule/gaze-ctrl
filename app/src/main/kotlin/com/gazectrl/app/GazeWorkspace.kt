package com.gazectrl.app

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalContext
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
    val view = LocalView.current
    var screenCalibration by remember { mutableStateOf<ScreenCalibration?>(null) }
    var boardSize by remember { mutableStateOf(IntSize.Zero) }
    val aspect = if (boardSize.height > 0) boardSize.width.toDouble() / boardSize.height else 0.0
    val activeProfile = profile?.takeIf { it.fitsViewport(aspect) }
    val pointer = remember { GazePointer() }
    val confirmation = remember { GazeConfirmation() }
    val appContext = LocalContext.current.applicationContext
    val pilotStore = remember(appContext) { PilotStore(appContext) }
    val setupStore = remember(appContext) { ActionSetupStore(appContext) }
    var actionSetup by remember(setupStore) { mutableStateOf(setupStore.load()) }
    var playground by remember { mutableStateOf(false) }
    var viewport by remember { mutableStateOf(DemoViewport()) }
    var customizeActions by remember { mutableStateOf(false) }
    var tileOptions by remember { mutableStateOf(false) }
    var cursor by remember { mutableStateOf<CursorReading?>(null) }
    var calibration by remember { mutableStateOf<CalibrationRun?>(null) }
    var validation by remember { mutableStateOf<ValidationRun?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var message by remember { mutableIntStateOf(0) }
    var results by remember { mutableStateOf<List<TargetResult>?>(null) }
    var mode by remember { mutableStateOf(ConfirmationMode.Wink) }
    var optionsOpen by remember { mutableStateOf(false) }
    var selectedId by remember { mutableStateOf<Int?>(null) }
    var dwellProgress by remember { mutableStateOf(0f) }
    var pilot by remember { mutableStateOf<HandheldPilot?>(null) }
    var pilotView by remember { mutableStateOf<PilotView?>(null) }
    var comfortable by remember { mutableStateOf<Boolean?>(null) }
    var pilotSaved by remember { mutableStateOf(true) }
    val reading = pilotView?.phase == PilotPhase.Reading
    val boardSetup = if (reading) pilot?.actionSetup else actionSetup.takeIf { playground }
    val boardTargets = remember(reading, playground, boardSetup) {
        when {
            playground -> listOf(demoTileTarget) + actionSetup.actionTargets()
            reading -> boardSetup?.actionTargets() ?: readingTargets
            else -> validationTargets
        }
    }
    val activeIds = remember(boardTargets) { boardTargets.map(GazeTarget::id).toSet() }

    fun clearGaze() {
        pointer.reset()
        confirmation.reset()
        cursor = null
        dwellProgress = 0f
        selectedId = null
    }

    fun startPilot(withActions: Boolean) {
        val now = SystemClock.elapsedRealtime()
        val running = HandheldPilot(
            mode, now,
            environment = PilotEnvironment.current(boardSize.width / density, boardSize.height / density),
            actionSetup = actionSetup.takeIf { withActions },
        )
        playground = false
        pilot = running
        pilotView = running.view(now)
        comfortable = null
        pilotSaved = true
        clearGaze()
        optionsOpen = false
    }

    LaunchedEffect(boardSize) {
        clearGaze()
        if (calibration?.size?.let { it != boardSize } == true) calibration = null
        if (validation?.size?.let { it != boardSize } == true) validation = null
        pilot = null
        pilotView = null
    }

    LaunchedEffect(pilot) {
        val running = pilot ?: return@LaunchedEffect
        while (running.phase != PilotPhase.Complete) {
            val now = SystemClock.elapsedRealtime()
            running.tick(now)
            pilotView = running.view(now)
            delay(100)
        }
    }

    LaunchedEffect(frame?.timestampMs, boardSize, boardTargets) {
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
                        onProfile(CalibrationProfile(
                            fitted.aspectRatio, fitted.xWeights, fitted.yWeights, fitting.screen,
                        )) -> 0
                        else -> R.string.calibration_session_only
                    }
                }
            }
            return@LaunchedEffect
        }

        val face = current.face
        val running = pilot
        running?.observeTracking(face != null)
        if (face == null || activeProfile == null) {
            pointer.reset()
            confirmation.reset()
            cursor = null
            dwellProgress = 0f
            validation?.window?.accept(current.timestampMs, usable = false)
            return@LaunchedEffect
        }
        val estimate = features?.let {
            pointer.update(activeProfile.predict(it), boardSize.width.toDouble(), boardSize.height.toDouble(),
                density, boardTargets)
        }
        val accuracyCheck = validation
        if (accuracyCheck != null) {
            cursor = estimate
            if (estimate == null) {
                accuracyCheck.window.accept(current.timestampMs, usable = false)
                pointer.reset()
            } else if (accuracyCheck.add(current.timestampMs, estimate, density) && accuracyCheck.target == null) {
                results = accuracyCheck.results.toList()
                validation = null
            }
            return@LaunchedEffect
        }
        if (results != null || optionsOpen || customizeActions || tileOptions || running?.phase == PilotPhase.ReadyToRead ||
            running?.phase == PilotPhase.Complete
        ) {
            pointer.reset()
            confirmation.reset()
            cursor = null
            dwellProgress = 0f
            return@LaunchedEffect
        }
        val decision = confirmation.update(
            current.timestampMs, mode, estimate?.highlightedId, activeIds,
            face.leftEye.blinkScore, face.rightEye.blinkScore,
            allowRightWink = boardSetup?.rightWinkEnabled == true,
        )
        if (!decision.freezeCursor) {
            cursor = estimate
            if (estimate == null) pointer.reset()
        }
        dwellProgress = decision.dwellProgress
        running?.observeHighlight(cursor?.highlightedId)
        decision.selectedId?.let { id ->
            selectedId = id
            if (running != null) {
                val now = SystemClock.elapsedRealtime()
                running.select(id, now)
                pilotView = running.view(now)
            } else if (playground) {
                actionSetup.actionFor(id)?.let { action ->
                    if (action == DemoAction.TileOptions) {
                        clearGaze()
                        tileOptions = true
                    } else {
                        viewport = viewport.perform(action)
                    }
                }
            }
        }
        decision.longPressedId?.let { id ->
            if (running?.phase == PilotPhase.Reading) {
                val now = SystemClock.elapsedRealtime()
                running.select(id, now, longPress = true)
                pilotView = running.view(now)
                selectedId = id
            } else if (playground) {
                clearGaze()
                if (id == DEMO_TILE_ID) tileOptions = true else customizeActions = true
            }
        }
    }

    LaunchedEffect(frame?.timestampMs) {
        delay(250)
        pilot?.observeTracking(false)
        pointer.reset()
        confirmation.reset()
        cursor = null
        dwellProgress = 0f
    }

    LaunchedEffect(selectedId) {
        if (selectedId != null) {
            delay(450)
            selectedId = null
        }
    }

    val calibrationTarget = calibration?.target
    val validationTarget = validation?.target
    val checking = calibration != null || validation != null || pilot != null
    val status = when {
        calibrationTarget != null && frame?.face == null -> R.string.gaze_face_missing
        calibrationTarget != null -> R.string.calibration_watch_target
        validationTarget != null && frame?.face == null -> R.string.gaze_face_missing
        validationTarget != null -> R.string.validation_watch_target
        pilotView?.phase == PilotPhase.Targets -> R.string.pilot_target_prompt
        pilotView?.phase == PilotPhase.ReadyToRead -> R.string.pilot_reading_ready
        pilotView?.phase == PilotPhase.Reading -> R.string.pilot_reading_timer
        pilotView?.phase == PilotPhase.Complete -> R.string.pilot_complete
        message != 0 -> message
        playground -> R.string.demo_status
        activeProfile != null -> if (mode == ConfirmationMode.Wink) R.string.wink_to_select else R.string.dwell_to_select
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
                Box {
                    TextButton(
                        onClick = { optionsOpen = true },
                        enabled = activeProfile != null && !checking,
                    ) { Text(stringResource(R.string.gaze_options)) }
                    DropdownMenu(expanded = optionsOpen, onDismissRequest = { optionsOpen = false }) {
                        ConfirmationMode.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(stringResource(option.label())) },
                                onClick = {
                                    mode = option
                                    message = 0
                                    confirmation.reset()
                                    cursor = null
                                    selectedId = null
                                    dwellProgress = 0f
                                    optionsOpen = false
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(if (playground) R.string.practice_selection else R.string.practice_actions)) },
                            onClick = {
                                playground = !playground
                                message = 0
                                clearGaze()
                                optionsOpen = false
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.customize_actions)) },
                            onClick = {
                                clearGaze()
                                optionsOpen = false
                                customizeActions = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.start_pilot)) },
                            onClick = { startPilot(withActions = false) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.start_action_pilot)) },
                            onClick = { startPilot(withActions = true) },
                        )
                    }
                }
                TextButton(onClick = onExit) { Text(stringResource(R.string.back_to_tracking)) }
            }
            Text(
                text = when (status) {
                    R.string.calibration_watch_target ->
                        stringResource(status, progress / CALIBRATION_SAMPLES + 1, calibrationPoints.size)
                    R.string.validation_watch_target -> stringResource(status, validationTarget!!.id)
                    R.string.pilot_target_prompt -> stringResource(
                        status, pilotView!!.trialNumber, HandheldPilot.TRIALS,
                        pilotView!!.targetId ?: 0, pilotView!!.secondsRemaining, stringResource(mode.label()),
                    )
                    R.string.pilot_reading_timer -> stringResource(status, pilotView!!.secondsRemaining)
                    R.string.demo_status -> stringResource(
                        status, viewport.row + 1, viewport.column + 1, viewport.zoomPercent,
                    )
                    else -> stringResource(status)
                },
                modifier = Modifier.heightIn(min = 52.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            GazeBoard(
                modifier = Modifier.weight(1f).fillMaxWidth().onSizeChanged { boardSize = it }
                    .onGloballyPositioned { coordinates ->
                        val display = view.display
                        val position = coordinates.positionOnScreen()
                        screenCalibration = if (position != Offset.Unspecified && display != null &&
                            display.displayId == android.view.Display.DEFAULT_DISPLAY
                        ) {
                            ScreenCalibration.measured(position.x, position.y, coordinates.size.width,
                                coordinates.size.height, DisplayGeometry.from(display))
                        } else null
                    },
                calibrationPoint = calibrationTarget,
                requestedId = validationTarget?.id ?: pilotView?.targetId,
                cursor = cursor,
                showTargets = activeProfile != null && calibration == null,
                targets = boardTargets,
                selectedId = selectedId,
                reading = reading,
                demoViewport = viewport.takeIf { playground },
                actionSetup = boardSetup,
            )
            LinearProgressIndicator(
                progress = {
                    if (calibration != null) progress.toFloat() / (calibrationPoints.size * CALIBRATION_SAMPLES)
                    else dwellProgress
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (checking) {
                            calibration = null
                            validation = null
                            pilot = null
                            pilotView = null
                            pointer.reset()
                            confirmation.reset()
                            cursor = null
                            selectedId = null
                            dwellProgress = 0f
                        } else {
                            progress = 0
                            message = 0
                            playground = false
                            calibration = CalibrationRun(boardSize, screenCalibration)
                            confirmation.reset()
                            cursor = null
                            selectedId = null
                            dwellProgress = 0f
                        }
                    },
                    enabled = boardSize.width > 0 && boardSize.height > 0,
                ) {
                    Text(stringResource(if (checking) R.string.cancel_calibration else R.string.calibrate_gaze))
                }
                OutlinedButton(
                    onClick = {
                        val running = pilot
                        confirmation.reset()
                        pointer.reset()
                        cursor = null
                        selectedId = null
                        dwellProgress = 0f
                        if (running?.phase == PilotPhase.ReadyToRead) {
                            val now = SystemClock.elapsedRealtime()
                            running.startReading(now)
                            pilotView = running.view(now)
                        } else {
                            message = 0
                            validation = ValidationRun(boardSize)
                        }
                    },
                    enabled = activeProfile != null && !playground &&
                        (!checking || pilotView?.phase == PilotPhase.ReadyToRead),
                ) {
                    Text(stringResource(
                        if (pilotView?.phase == PilotPhase.ReadyToRead) R.string.start_reading
                        else R.string.check_gaze_accuracy,
                    ))
                }
            }
        }
    }
    if (customizeActions) {
        ActionSetupDialog(
            setup = actionSetup,
            onSave = {
                actionSetup = it
                setupStore.save(it)
                clearGaze()
                customizeActions = false
            },
            onDismiss = {
                clearGaze()
                customizeActions = false
            },
        )
    }
    if (tileOptions) {
        AlertDialog(
            onDismissRequest = { tileOptions = false },
            title = { Text(stringResource(R.string.tile_options)) },
            text = { Text(stringResource(R.string.tile_position, viewport.row + 1, viewport.column + 1)) },
            confirmButton = {
                TextButton(onClick = {
                    viewport = DemoViewport()
                    clearGaze()
                    tileOptions = false
                }) { Text(stringResource(R.string.reset_playground)) }
            },
            dismissButton = {
                TextButton(onClick = { tileOptions = false }) { Text(stringResource(R.string.close_results)) }
            },
        )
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
    pilot?.takeIf { pilotView?.phase == PilotPhase.Complete }?.let { report ->
        val answer = comfortable
        if (answer == null) {
            AlertDialog(
                onDismissRequest = {},
                title = { Text(stringResource(R.string.pilot_comfort_title)) },
                text = { Text(stringResource(R.string.pilot_comfort_question)) },
                confirmButton = {
                    TextButton(onClick = {
                        pilotSaved = pilotStore.save(report, true)
                        comfortable = true
                    }) { Text(stringResource(R.string.pilot_comfort_yes)) }
                },
                dismissButton = {
                    TextButton(onClick = {
                        pilotSaved = pilotStore.save(report, false)
                        comfortable = false
                    }) { Text(stringResource(R.string.pilot_comfort_no)) }
                },
            )
        } else {
            PilotSummary(report, answer, pilotSaved) {
                pilot = null
                pilotView = null
                pointer.reset()
                confirmation.reset()
                cursor = null
                selectedId = null
                dwellProgress = 0f
                message = 0
            }
        }
    }
}

private fun ConfirmationMode.label(): Int = when (this) {
    ConfirmationMode.Wink -> R.string.mode_wink
    ConfirmationMode.Dwell -> R.string.mode_dwell
}

@Composable
private fun PilotSummary(pilot: HandheldPilot, comfortable: Boolean, saved: Boolean, onClose: () -> Unit) {
    val correct = pilot.trials.count { it.selectedId == it.requestedId }
    val missed = pilot.trials.count { it.selectedId == null }
    val aimedButMissed = pilot.trials.count { it.selectedId == null && it.sawRequestedHighlight }
    val meanMs = pilot.trials.filter { it.selectedId != null }.map { it.elapsedMs }.average()
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.pilot_report, stringResource(pilot.mode.label()))) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(stringResource(R.string.pilot_correct, correct, HandheldPilot.TRIALS))
                Text(stringResource(R.string.pilot_wrong, HandheldPilot.TRIALS - correct - missed))
                Text(stringResource(R.string.pilot_missed, missed, aimedButMissed))
                Text(stringResource(R.string.pilot_accidents, pilot.accidentalClicks))
                if (pilot.actionSetup != null) Text(stringResource(R.string.pilot_long_presses, pilot.accidentalLongPresses))
                Text(stringResource(R.string.pilot_tracking_interruptions, pilot.trackingInterruptions))
                pilot.environment?.let {
                    Text(stringResource(R.string.pilot_device, it.device, it.androidApi))
                    Text(stringResource(R.string.pilot_target_geometry,
                        it.smallestTargetWidthDp, it.smallestTargetHeightDp, it.closestHorizontalGapDp))
                }
                if (!meanMs.isNaN()) Text(stringResource(R.string.pilot_time, meanMs / 1000))
                Text(stringResource(if (comfortable) R.string.pilot_comfort_yes else R.string.pilot_comfort_no))
                if (!saved) Text(stringResource(R.string.pilot_save_error))
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.close_results)) } },
    )
}

@Composable
private fun GazeBoard(
    modifier: Modifier,
    calibrationPoint: GazePoint?,
    requestedId: Int?,
    cursor: CursorReading?,
    showTargets: Boolean,
    targets: List<GazeTarget>,
    selectedId: Int?,
    reading: Boolean,
    demoViewport: DemoViewport?,
    actionSetup: ActionSetup?,
) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.clip(RoundedCornerShape(20.dp)).background(colors.surfaceContainerLow)) {
        if (demoViewport != null) {
            DemoMap(demoViewport, Modifier.fillMaxWidth().fillMaxHeight(.60f))
        }
        if (reading) {
            Column(
                modifier = Modifier.fillMaxWidth().fillMaxHeight(if (actionSetup != null) .62f else .72f)
                    .verticalScroll(rememberScrollState()).padding(16.dp),
            ) {
                Text(stringResource(R.string.pilot_passage), style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (showTargets) {
            targets.forEach { target ->
                val highlighted = cursor?.highlightedId == target.id
                val selected = selectedId == target.id
                val requested = requestedId == target.id
                Surface(
                    modifier = Modifier
                        .absoluteOffset(
                            x = maxWidth * (target.center.x - target.width / 2).toFloat(),
                            y = maxHeight * (target.center.y - target.height / 2).toFloat(),
                        )
                        .size(maxWidth * target.width.toFloat(), maxHeight * target.height.toFloat()),
                    shape = RoundedCornerShape(10.dp),
                    color = when {
                        selected -> colors.tertiaryContainer
                        highlighted -> colors.primaryContainer
                        else -> colors.surface
                    },
                    border = BorderStroke(
                        if (requested || highlighted || selected) 2.dp else 1.dp,
                        when {
                            requested || selected -> colors.tertiary
                            highlighted -> colors.primary
                            else -> colors.outlineVariant
                        },
                    ),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        val action = actionSetup?.actionFor(target.id)
                        Text(
                            when {
                                target.id == DEMO_TILE_ID -> stringResource(R.string.focused_tile)
                                action != null -> stringResource(action.label())
                                selected -> stringResource(R.string.target_selected, target.id)
                                else -> stringResource(R.string.target_number, target.id)
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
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

private val readingTargets = listOf(
    GazeTarget(1, GazePoint(.23, .83), .20, .12),
    GazeTarget(2, GazePoint(.50, .83), .20, .12),
    GazeTarget(3, GazePoint(.77, .83), .20, .12),
)

private const val CALIBRATION_SAMPLES = 12
private const val VALIDATION_SAMPLES = 8

private class CalibrationRun(val size: IntSize, val screen: ScreenCalibration?) {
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
