package com.gazectrl.app

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import kotlin.random.Random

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

internal class HandheldPilot(
    val mode: ConfirmationMode,
    nowMs: Long,
    random: Random = Random.Default,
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
    private val accidentalSelections = mutableListOf<Int>()
    val accidentalClicks: Int get() = accidentalSelections.size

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

    fun select(id: Int, nowMs: Long) {
        val previous = phase
        val previousTrial = trials.size
        tick(nowMs)
        if (phase != previous || trials.size != previousTrial) return
        when (phase) {
            PilotPhase.Targets -> finishTrial(id, nowMs)
            PilotPhase.Reading -> accidentalSelections.add(id)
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
            .put("version", 1)
            .put("mode", pilot.mode.name)
            .put("comfortable", comfortable)
            .put("accidentalClicks", pilot.accidentalClicks)
            .put("trials", trials)
        val file = AtomicFile(File(context.noBackupFilesDir, "pilot-${pilot.mode.name.lowercase()}.json"))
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
