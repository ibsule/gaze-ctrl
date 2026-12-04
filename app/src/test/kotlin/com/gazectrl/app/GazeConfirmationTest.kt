package com.gazectrl.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GazeConfirmationTest {
    private val controller = GazeConfirmation()

    @Test
    fun freezesTheStableTargetAndFiresOnceOnReopening() {
        frame(0)
        frame(140)
        val closed = frame(180, target = 2, left = .9f)
        assertTrue(closed.freezeCursor)
        assertNull(closed.selectedId)
        assertEquals(1, frame(340, target = 2).selectedId)
        assertNull(frame(380, target = 2).selectedId)
    }

    @Test
    fun ordinaryBlinkRightWinkAndShortClosureDoNotSelect() {
        for ((left, right, reopened) in listOf(Triple(.9f, .9f, 350L), Triple(0f, .9f, 350L), Triple(.9f, 0f, 240L))) {
            controller.reset()
            frame(0)
            frame(140)
            frame(180, left = left, right = right)
            assertNull(frame(reopened).selectedId)
        }
    }

    @Test
    fun staleFrameAndRemovedTargetCancelAFrozenWink() {
        frame(0)
        frame(140)
        frame(180, left = .9f)
        assertNull(frame(490).selectedId)
        controller.reset()
        frame(0)
        frame(140)
        frame(180, left = .9f)
        assertNull(frame(340, ids = setOf(2)).selectedId)
    }

    @Test
    fun rightWinkLongPressesTheFrozenTargetOnlyWhenEnabled() {
        fun right(ms: Long, target: Int = 1, closed: Boolean = false, enabled: Boolean = true) =
            controller.update(ms, ConfirmationMode.Wink, target, setOf(1, 2), 0f, if (closed) .9f else 0f, enabled)

        right(0)
        right(140)
        assertTrue(right(180, target = 2, closed = true).freezeCursor)
        val reopened = right(340, target = 2)
        assertEquals(1, reopened.longPressedId)
        assertNull(reopened.selectedId)
        assertNull(right(400).longPressedId)

        controller.reset()
        right(0, enabled = false)
        right(140, enabled = false)
        right(180, closed = true, enabled = false)
        assertNull(right(340, enabled = false).longPressedId)
    }

    @Test
    fun dwellPausesForABlinkAndCannotRepeatUntilGazeMoves() {
        fun hold(ms: Long, target: Int? = 1, blink: Float = 0f) =
            controller.update(ms, ConfirmationMode.Dwell, target, setOf(1, 2), blink, blink)

        hold(0)
        hold(200)
        hold(400)
        assertTrue(hold(450, blink = .9f).freezeCursor)
        hold(520)
        hold(720)
        assertEquals(1, hold(830).selectedId)
        assertNull(hold(1030).selectedId)
        hold(1100, target = null)
        hold(1200)
        for (time in 1400L..1800L step 200) assertNull(hold(time).selectedId)
        assertEquals(1, hold(1920).selectedId)
    }

    @Test
    fun sustainedUncertainEyeOpennessClearsDwellProgress() {
        fun hold(ms: Long, blink: Float = 0f) =
            controller.update(ms, ConfirmationMode.Dwell, 1, setOf(1), blink, blink)

        hold(0)
        hold(200)
        hold(400)
        hold(450, blink = .5f)
        hold(600, blink = .5f)
        assertEquals(0f, hold(740, blink = .5f).dwellProgress, 0f)
        hold(800)
        hold(1000)
        assertNull(hold(1200).selectedId)
    }

    private fun frame(
        ms: Long, target: Int? = 1, left: Float = 0f, right: Float = 0f, ids: Set<Int> = setOf(1, 2),
    ) = controller.update(ms, ConfirmationMode.Wink, target, ids, left, right)
}
