package com.gazectrl.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenCalibrationTest {
    @Test
    fun placesTheCursorInTheOriginalCalibrationBoard() {
        val display = DisplayGeometry(1080, 2400, 0)
        val calibration = ScreenCalibration(50, 400, 980, 1700, display)
        assertTrue(calibration.matches(display))
        assertEquals(GazePoint(540.0, 1250.0), calibration.project(GazePoint(.5, .5)))
        assertEquals(GazePoint(0.0, 2399.0), calibration.project(GazePoint(-1.0, 2.0)))
        assertNull(calibration.project(GazePoint(Double.NaN, .5)))
    }

    @Test
    fun rejectsDisplayChangesAndOutOfBoundsBoards() {
        val display = DisplayGeometry(1080, 2400, 0)
        val calibration = ScreenCalibration(50, 400, 980, 1700, display)
        assertFalse(calibration.matches(display.copy(rotation = 1)))
        assertFalse(calibration.matches(display.copy(width = 1440)))
        assertFalse(calibration.copy(top = 900).matches(display))
    }
}
