package com.gazectrl.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureGateTest {
    private val window = GestureWindow("reader", 12)

    @Test
    fun aFreshFrameAndExplicitArmPermitOnlyOneSwipe() {
        val gate = GestureGate()
        gate.setWindow(window, 0)
        gate.track(400)
        assertNull(gate.consume(400))
        assertTrue(gate.arm(CrossAppAction.SwipeUp, 400))
        gate.track(530)
        assertEquals(CrossAppAction.SwipeUp, gate.consume(530))
        assertNull(gate.consume(540))
    }

    @Test
    fun consumesOnlyTheExplicitlyArmedAction() {
        val gate = GestureGate()
        gate.setWindow(window, 0)
        gate.track(400)
        assertTrue(gate.arm(CrossAppAction.Tap, 400))
        assertFalse(gate.arm(CrossAppAction.SwipeUp, 410))
        assertEquals(CrossAppAction.Tap, gate.consume(420))
        assertNull(gate.consume(430))
    }

    @Test
    fun eachSwipeDirectionRequiresItsOwnArm() {
        val gate = GestureGate()
        gate.setWindow(window, 0)
        val swipes = listOf(
            CrossAppAction.SwipeUp, CrossAppAction.SwipeDown,
            CrossAppAction.SwipeLeft, CrossAppAction.SwipeRight,
        )
        swipes.forEachIndexed { index, action ->
            val now = 400L + index * 300
            gate.track(now)
            assertTrue(gate.arm(action, now + 10))
            assertEquals(action, gate.consume(now + 20))
            assertNull(gate.consume(now + 30))
        }
    }

    @Test
    fun longPressNeedsItsOwnArmAndCancelsWhenTheWindowChanges() {
        val gate = GestureGate()
        gate.setWindow(window, 0)
        gate.track(400)
        assertTrue(gate.arm(CrossAppAction.LongPress, 400))
        gate.setWindow(window.copy(windowId = 13), 500)
        gate.track(850)
        assertNull(gate.consume(850))
        assertTrue(gate.arm(CrossAppAction.LongPress, 850))
        assertEquals(CrossAppAction.LongPress, gate.consume(900))
        assertNull(gate.consume(910))
    }

    @Test
    fun changingWindowsOrLosingTrackingDisarmsTheGesture() {
        val gate = GestureGate()
        gate.setWindow(window, 0)
        gate.track(400)
        assertTrue(gate.arm(CrossAppAction.SwipeUp, 400))
        gate.setWindow(window.copy(windowId = 13), 440)
        gate.track(800)
        assertNull(gate.consume(800))
        assertTrue(gate.arm(CrossAppAction.SwipeUp, 800))
        gate.clearTracking()
        gate.track(850)
        assertNull(gate.consume(850))
    }

    @Test
    fun canArmWithoutAWindowIdAndDisarmsOnTheNextWindowEvent() {
        val gate = GestureGate()
        val browser = GestureWindow("browser", null)
        assertTrue(gate.setWindow(browser, 0))
        gate.track(400)
        assertTrue(gate.arm(CrossAppAction.SwipeUp, 400))
        assertTrue(gate.setWindow(browser, 410))
        gate.track(440)
        assertNull(gate.consume(440))
        assertFalse(gate.arm(CrossAppAction.SwipeUp, 440))
        gate.track(720)
        assertTrue(gate.arm(CrossAppAction.SwipeUp, 720))
        assertTrue(gate.setWindow(null, 730))
        gate.track(1050)
        assertFalse(gate.arm(CrossAppAction.SwipeUp, 1050))
    }

    @Test
    fun rejectsStaleFramesExpiryAndWindowTransitions() {
        val gate = GestureGate()
        gate.setWindow(window, 0)
        gate.track(100)
        assertFalse(gate.arm(CrossAppAction.SwipeUp, 100))
        gate.track(420)
        assertTrue(gate.arm(CrossAppAction.SwipeUp, 420))
        assertNull(gate.consume(700))
        gate.track(710)
        assertTrue(gate.arm(CrossAppAction.SwipeUp, 710))
        gate.track(10_711)
        assertNull(gate.consume(10_711))
    }
}
