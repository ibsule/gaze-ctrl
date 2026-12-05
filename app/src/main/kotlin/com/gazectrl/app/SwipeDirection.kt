package com.gazectrl.app

internal enum class SwipeDirection(private val horizontal: Int, private val vertical: Int) {
    Up(0, -1),
    Down(0, 1),
    Left(-1, 0),
    Right(1, 0);

    fun path(width: Int, height: Int): SwipePath {
        val center = GazePoint(width * .49, height * .56)
        val offsetX = width * .18 * horizontal
        val offsetY = height * .18 * vertical
        return SwipePath(
            start = GazePoint(center.x - offsetX, center.y - offsetY),
            end = GazePoint(center.x + offsetX, center.y + offsetY),
        )
    }
}

internal data class SwipePath(val start: GazePoint, val end: GazePoint)
