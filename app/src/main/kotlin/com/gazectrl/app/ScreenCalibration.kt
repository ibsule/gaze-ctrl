package com.gazectrl.app

import android.graphics.Point
import android.view.Display
import android.view.Surface
import kotlin.math.roundToInt

internal data class DisplayGeometry(val width: Int, val height: Int, val rotation: Int) {
    companion object {
        @Suppress("DEPRECATION")
        fun from(display: Display): DisplayGeometry {
            val size = Point().also(display::getRealSize)
            return DisplayGeometry(size.x, size.y, display.rotation)
        }
    }
}

internal data class ScreenCalibration(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
    val display: DisplayGeometry,
) {
    fun matches(other: DisplayGeometry): Boolean =
        display == other && display.rotation == Surface.ROTATION_0 &&
            left >= 0 && top >= 0 && width > 0 && height > 0 &&
            left <= display.width - width && top <= display.height - height

    fun project(point: GazePoint): GazePoint? {
        if (!point.x.isFinite() || !point.y.isFinite()) return null
        return GazePoint(
            (left + point.x * width).coerceIn(0.0, display.width - 1.0),
            (top + point.y * height).coerceIn(0.0, display.height - 1.0),
        )
    }

    companion object {
        fun measured(x: Float, y: Float, width: Int, height: Int, display: DisplayGeometry): ScreenCalibration? {
            if (!x.isFinite() || !y.isFinite()) return null
            return ScreenCalibration(x.roundToInt(), y.roundToInt(), width, height, display)
                .takeIf { it.matches(display) }
        }
    }
}
