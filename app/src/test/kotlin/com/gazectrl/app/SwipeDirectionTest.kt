package com.gazectrl.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeDirectionTest {
    @Test
    fun directionControlsTheAxisAndOrderOfTheEndpoints() {
        val up = SwipeDirection.Up.path(1080, 2400)
        val down = SwipeDirection.Down.path(1080, 2400)
        val left = SwipeDirection.Left.path(1080, 2400)
        val right = SwipeDirection.Right.path(1080, 2400)

        assertEquals(up.start.x, up.end.x, 0.0)
        assertTrue(up.start.y > up.end.y)
        assertEquals(up.start, down.end)
        assertEquals(up.end, down.start)
        assertEquals(left.start.y, left.end.y, 0.0)
        assertTrue(left.start.x > left.end.x)
        assertEquals(left.start, right.end)
        assertEquals(left.end, right.start)
    }

    @Test
    fun endpointsStayAwayFromTheDisplayEdges() {
        for (direction in SwipeDirection.entries) {
            val path = direction.path(720, 1600)
            for (point in listOf(path.start, path.end)) {
                assertTrue(point.x in 144.0..576.0)
                assertTrue(point.y in 320.0..1280.0)
            }
        }
    }
}
