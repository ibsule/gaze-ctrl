package com.gazectrl.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoActionsTest {
    @Test
    fun swipesRevealTheExpectedAdjacentCellsAndStopAtTheEdges() {
        val start = DemoViewport()
        assertEquals(4, start.perform(DemoAction.SwipeLeft).column)
        assertEquals(2, start.perform(DemoAction.SwipeRight).column)
        assertEquals(4, start.perform(DemoAction.SwipeUp).row)
        assertEquals(2, start.perform(DemoAction.SwipeDown).row)
        val edge = DemoViewport(row = 6, column = 0)
        assertEquals(edge, edge.perform(DemoAction.SwipeUp))
        assertEquals(edge, edge.perform(DemoAction.SwipeRight))
    }

    @Test
    fun zoomMovesOneStepAndStopsAtTheBounds() {
        assertEquals(125, DemoViewport().perform(DemoAction.ZoomIn).zoomPercent)
        assertEquals(75, DemoViewport().perform(DemoAction.ZoomOut).zoomPercent)
        assertEquals(200, DemoViewport(zoomStep = 8).perform(DemoAction.ZoomIn).zoomPercent)
        assertEquals(75, DemoViewport(zoomStep = 3).perform(DemoAction.ZoomOut).zoomPercent)
    }

    @Test
    fun remappingSwapsExistingActionsAndDisabledSlotsCannotBeAimedAt() {
        val remapped = ActionSetup().assign(0, DemoAction.ZoomIn)
        assertEquals(DemoAction.ZoomIn, remapped.actionFor(21))
        assertEquals(DemoAction.SwipeLeft, remapped.actionFor(26))
        val disabled = remapped.assign(0, DemoAction.Disabled)
        assertTrue(disabled.actionTargets().none { it.id == 21 })
        assertEquals(5, disabled.actionTargets().size)
    }
}
