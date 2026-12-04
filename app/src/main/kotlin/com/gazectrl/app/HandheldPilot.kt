package com.gazectrl.app

import android.content.Context
import android.os.Build
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import kotlin.random.Random
import kotlin.math.abs

internal enum class PilotPhase { Targets, ReadyToRead, Reading, Complete }

internal data class SelectionTrial(
    val requestedId: Int,
    val selectedId: Int?,
    val elapsedMs: Long,
    val sawRequestedHighlight: Boolean,
)

internal data class PilotView(
    val phase: PilotPhase,
    val trialNumber: Int,
    val targetId: Int?,
    val secondsRemaining: Int,
)

internal data class PilotEnvironment(
    val device: String,
    val androidApi: Int,
    val boardWidthDp: Double,
    val boardHeightDp: Double,
) {
    val smallestTargetWidthDp get() = validationTargets.minOf { it.width } * boardWidthDp
    val smallestTargetHeightDp get() = validationTargets.minOf { it.height } * boardHeightDp
    val closestHorizontalGapDp: Double
        get() = validationTargets.groupBy { it.center.y }.values
            .flatMap { row -> row.sortedBy { it.center.x }.zipWithNext() }
            .minOf { (a, b) -> abs(b.center.x - a.center.x) - (a.width + b.width) / 2 } * boardWidthDp

    companion object {
        fun current(widthDp: Double, heightDp: Double) =
            PilotEnvironment(Build.MODEL, Build.VERSION.SDK_INT, widthDp, heightDp)
    }
}

internal class HandheldPilot(
    val mode: ConfirmationMode,
    nowMs: Long,
    random: Random = Random.Default,
    val environment: PilotEnvironment? = null,
    val actionSetup: ActionSetup? = null,
) {
    private val targets = buildList {
        while (size < TRIALS) {
            val previous = lastOrNull()
            val group = validationTargets.map { it.id }.shuffled(random).toMutableList()
            if (group.first() == previous) group.add(group.removeAt(0))
            addAll(group.take(TRIALS - size))
        }
    }
    private val recordedTrials = mutableListOf<SelectionTrial>()
    val trials: List<SelectionTrial> get() = recordedTrials
    var accidentalClicks = 0
        private set
    var accidentalLongPresses = 0
        private set
    var trackingInterruptions = 0
        private set
    private var wasTracking = false

    var phase = PilotPhase.Targets
        private set
    private var startedMs = nowMs
    private var sawRequestedHighlight = false

    fun view(nowMs: Long): PilotView {
        val duration = when (phase) {
            PilotPhase.Targets -> TRIAL_MS
            PilotPhase.Reading -> READING_MS
            else -> 0L
        }
        val remaining = (duration - (nowMs - startedMs)).coerceAtLeast(0)
        return PilotView(phase, (trials.size + 1).coerceAtMost(TRIALS), targets.getOrNull(trials.size),
            ((remaining + 999) / 1000).toInt())
    }

    fun observeHighlight(id: Int?) {
        if (phase == PilotPhase.Targets && targets[trials.size] == id) sawRequestedHighlight = true
    }

    fun observeTracking(valid: Boolean) {
        if (phase != PilotPhase.Targets && phase != PilotPhase.Reading) return
        if (wasTracking && !valid) trackingInterruptions++
        wasTracking = valid
    }

    fun select(id: Int, nowMs: Long, longPress: Boolean = false) {
        val previous = phase
        val previousTrial = trials.size
        tick(nowMs)
        if (phase != previous || trials.size != previousTrial) return
        when (phase) {
            PilotPhase.Targets -> if (!longPress) finishTrial(id, nowMs)
            PilotPhase.Reading -> {
                accidentalClicks++
                if (longPress) accidentalLongPresses++
            }
            else -> Unit
        }
    }

    fun tick(nowMs: Long) {
        when (phase) {
            PilotPhase.Targets -> if (nowMs - startedMs >= TRIAL_MS) finishTrial(null, nowMs)
            PilotPhase.Reading -> if (nowMs - startedMs >= READING_MS) phase = PilotPhase.Complete
            else -> Unit
        }
    }

    fun startReading(nowMs: Long) {
        if (phase != PilotPhase.ReadyToRead) return
        startedMs = nowMs
        wasTracking = false
        phase = PilotPhase.Reading
    }

    private fun finishTrial(selectedId: Int?, nowMs: Long) {
        recordedTrials.add(SelectionTrial(
            targets[trials.size], selectedId, (nowMs - startedMs).coerceIn(0, TRIAL_MS), sawRequestedHighlight,
        ))
        sawRequestedHighlight = false
        startedMs = nowMs
        if (trials.size == TRIALS) phase = PilotPhase.ReadyToRead
    }

    companion object {
        const val TRIALS = 20
        const val TRIAL_MS = 10_000L
        const val READING_MS = 120_000L
    }
}

internal class PilotStore(private val context: Context) {
    fun save(pilot: HandheldPilot, comfortable: Boolean): Boolean {
        val trials = JSONArray()
        pilot.trials.forEach {
            trials.put(JSONObject()
                .put("requested", it.requestedId)
                .put("selected", it.selectedId ?: JSONObject.NULL)
                .put("elapsedMs", it.elapsedMs)
                .put("sawRequestedHighlight", it.sawRequestedHighlight))
        }
        val record = JSONObject()
            .put("version", 2)
            .put("mode", pilot.mode.name)
            .put("comfortable", comfortable)
            .put("accidentalClicks", pilot.accidentalClicks)
            .put("accidentalLongPresses", pilot.accidentalLongPresses)
            .put("trackingInterruptions", pilot.trackingInterruptions)
            .put("trials", trials)
        pilot.environment?.let { environment ->
            val targets = JSONArray()
            validationTargets.forEach {
                targets.put(JSONObject()
                    .put("id", it.id)
                    .put("centerXDp", it.center.x * environment.boardWidthDp)
                    .put("centerYDp", it.center.y * environment.boardHeightDp)
                    .put("widthDp", it.width * environment.boardWidthDp)
                    .put("heightDp", it.height * environment.boardHeightDp))
            }
            record.put("device", environment.device)
                .put("androidApi", environment.androidApi)
                .put("boardWidthDp", environment.boardWidthDp)
                .put("boardHeightDp", environment.boardHeightDp)
                .put("targets", targets)
        }
        pilot.actionSetup?.let {
            record.put("readingControls", JSONArray(it.controls.map(DemoAction::name)))
                .put("rightWinkEnabled", it.rightWinkEnabled)
        }
        val variant = if (pilot.actionSetup == null) "" else "-actions"
        val file = AtomicFile(File(context.noBackupFilesDir, "pilot-${pilot.mode.name.lowercase()}$variant.json"))
        val output = try {
            file.startWrite()
        } catch (_: IOException) {
            return false
        }
        return try {
            output.write(record.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(output)
            true
        } catch (_: IOException) {
            file.failWrite(output)
            false
        }
    }
}
