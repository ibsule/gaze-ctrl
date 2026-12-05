package com.gazectrl.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeGateTest {
    private val window = SwipeWindow("reader", 12)

    @Test
    fun aFreshFrameAndExplicitArmPermitOnlyOneSwipe() {
        val gate = SwipeGate()
        gate.setWindow(window, 0)
        gate.track(400)
        assertFalse(gate.consume(400))
        assertTrue(gate.arm(400))
        gate.track(530)
        assertTrue(gate.consume(530))
        assertFalse(gate.consume(540))
    }

    @Test
    fun changingWindowsOrLosingTrackingDisarmsTheGesture() {
        val gate = SwipeGate()
        gate.setWindow(window, 0)
        gate.track(400)
        assertTrue(gate.arm(400))
        gate.setWindow(window.copy(windowId = 13), 440)
        gate.track(800)
        assertFalse(gate.consume(800))
        assertTrue(gate.arm(800))
        gate.clearTracking()
        gate.track(850)
        assertFalse(gate.consume(850))
    }

    @Test
    fun rejectsStaleFramesExpiryAndWindowTransitions() {
        val gate = SwipeGate()
        gate.setWindow(window, 0)
        gate.track(100)
        assertFalse(gate.arm(100))
        gate.track(420)
        assertTrue(gate.arm(420))
        assertFalse(gate.consume(700))
        gate.track(710)
        assertTrue(gate.arm(710))
        gate.track(10_711)
        assertFalse(gate.consume(10_711))
    }
}
