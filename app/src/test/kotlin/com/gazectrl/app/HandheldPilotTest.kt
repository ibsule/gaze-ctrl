package com.gazectrl.app

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HandheldPilotTest {
    @Test
    fun countsFirstAttemptsMissesAndReadingClicksSeparately() {
        var now = 0L
        val pilot = HandheldPilot(ConfirmationMode.Wink, now, Random(34))
        val first = pilot.view(now).targetId!!
        pilot.observeHighlight(first)
        pilot.select(first, now + 500)
        assertEquals(500L, pilot.trials[0].elapsedMs)
        assertTrue(pilot.trials[0].sawRequestedHighlight)

        now += 500
        val second = pilot.view(now).targetId!!
        assertTrue(second != first)
        pilot.select(if (second == 1) 2 else 1, now + 650)
        assertFalse(pilot.trials[1].sawRequestedHighlight)
        assertTrue(pilot.trials[1].selectedId != second)

        now += 650 + HandheldPilot.TRIAL_MS
        pilot.select(pilot.view(now).targetId!!, now)
        assertEquals(3, pilot.trials.size)
        assertNull(pilot.trials[2].selectedId)
        repeat(17) {
            now += 1000
            pilot.select(pilot.view(now).targetId!!, now)
        }
        assertEquals(PilotPhase.ReadyToRead, pilot.phase)
        assertEquals(20, pilot.trials.size)
        assertTrue(pilot.trials.zipWithNext().none { (a, b) -> a.requestedId == b.requestedId })

        pilot.startReading(now)
        pilot.select(1, now + 1000, longPress = true)
        pilot.select(2, now + HandheldPilot.READING_MS)
        assertEquals(1, pilot.accidentalClicks)
        assertEquals(1, pilot.accidentalLongPresses)
        assertEquals(PilotPhase.Complete, pilot.phase)
    }

    @Test
    fun recordsTrackingInterruptionsOnceAndReportsPhysicalTargetGeometry() {
        val environment = PilotEnvironment("Test phone", 36, 400.0, 600.0)
        val pilot = HandheldPilot(ConfirmationMode.Wink, 0L, environment = environment)
        pilot.observeTracking(false)
        pilot.observeTracking(true)
        pilot.observeTracking(false)
        pilot.observeTracking(false)
        pilot.observeTracking(true)
        pilot.observeTracking(false)

        assertEquals(2, pilot.trackingInterruptions)
        assertEquals(60.0, environment.smallestTargetWidthDp, .001)
        assertEquals(60.0, environment.smallestTargetHeightDp, .001)
        assertEquals(18.0, environment.closestHorizontalGapDp, .001)
    }
}
