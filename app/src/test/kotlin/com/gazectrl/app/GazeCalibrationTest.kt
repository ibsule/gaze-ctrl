package com.gazectrl.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GazeCalibrationTest {
    @Test
    fun fitsAimingCoordinatesOutsideCalibrationPoints() {
        val profile = CalibrationProfile.fit(calibrationPoints.map { point ->
            CalibrationSample(featuresAt(point), point)
        }, 0.75)

        assertNotNull(profile)
        val heldOut = GazePoint(.26, .62)
        assertTrue(profile!!.predict(featuresAt(heldOut)).distanceTo(heldOut) < .025)
        assertTrue(profile.fitsViewport(.77))
        assertFalse(profile.fitsViewport(1.0))
    }

    @Test
    fun rejectsSamplesThatNeverFollowTheTargets() {
        assertNull(CalibrationProfile.fit(calibrationPoints.map { point ->
            CalibrationSample(GazeFeatures(.02, .02, .01, .01), point)
        }, .75))
    }

    @Test
    fun leavesAChoiceBetweenNearbyButtonsUnhighlighted() {
        val pointer = GazePointer()
        val between = pointer.update(GazePoint(.3975, .23), 360.0, 480.0, 1.0)
        assertNull(between.highlightedId)

        pointer.reset()
        val aim = GazePoint(.45, .23)
        val reading = pointer.update(aim, 360.0, 480.0, 1.0)
        assertEquals(2, reading.highlightedId)
        assertEquals(aim, reading.raw)
        assertEquals(GazePoint(.50, .23), reading.position)
    }

    @Test
    fun waitsAfterFaceLossAndRejectsRepeatedTimestamps() {
        val fixation = FixationWindow()
        for (time in 1000L..1600L step 100) fixation.accept(time, true)
        assertEquals(1, fixation.acceptedSamples)
        assertFalse(fixation.accept(1600, true))
        assertFalse(fixation.accept(1630, false))
        assertFalse(fixation.accept(1700, true))
        for (time in 1800L..2300L step 100) fixation.accept(time, true)
        assertEquals(2, fixation.acceptedSamples)
    }

    private fun featuresAt(point: GazePoint) =
        GazeFeatures(.25 * (point.x - .5), .25 * (point.y - .5), 0.0, 0.0)
}
