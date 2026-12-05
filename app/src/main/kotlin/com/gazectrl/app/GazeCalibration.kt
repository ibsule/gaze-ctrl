package com.gazectrl.app

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

internal data class GazePoint(val x: Double, val y: Double) {
    fun distanceTo(other: GazePoint, width: Double = 1.0, height: Double = 1.0): Double =
        hypot((x - other.x) * width, (y - other.y) * height)
}

internal data class GazeFeatures(
    val eyeX: Double,
    val eyeY: Double,
    val headX: Double,
    val headY: Double,
) {
    fun values() = doubleArrayOf(1.0, eyeX, eyeY, headX, headY)
}

internal fun TrackedFace.gazeFeatures(): GazeFeatures? {
    if (leftEye.blinkScore > 0.55f || rightEye.blinkScore > 0.55f) return null
    val left = leftEye.irisOffset() ?: return null
    val right = rightEye.irisOffset() ?: return null
    return GazeFeatures(
        (left.x + right.x) / 2,
        (left.y + right.y) / 2,
        transform[8].toDouble(),
        transform[9].toDouble(),
    ).takeIf { it.values().all(Double::isFinite) }
}

private fun TrackedEye.irisOffset(): GazePoint? {
    // Orient both eye axes toward increasing image X before combining the eyes.
    val first = if (innerCorner.x < outerCorner.x) innerCorner else outerCorner
    val second = if (first === innerCorner) outerCorner else innerCorner
    val dx = (second.x - first.x).toDouble()
    val dy = (second.y - first.y).toDouble()
    val lengthSquared = dx * dx + dy * dy
    if (lengthSquared < 0.0001) return null
    val x = iris.x - (first.x + second.x) / 2.0
    val y = iris.y - (first.y + second.y) / 2.0
    return GazePoint((x * dx + y * dy) / lengthSquared, (y * dx - x * dy) / lengthSquared)
}

internal data class CalibrationSample(val features: GazeFeatures, val target: GazePoint)

internal class CalibrationProfile(
    val aspectRatio: Double,
    val xWeights: List<Double>,
    val yWeights: List<Double>,
    val screen: ScreenCalibration? = null,
) {
    init {
        require(aspectRatio > 0 && aspectRatio.isFinite())
        require(xWeights.size == FEATURE_COUNT && yWeights.size == FEATURE_COUNT)
        require(xWeights.all(Double::isFinite) && yWeights.all(Double::isFinite))
    }

    fun fitsViewport(aspect: Double): Boolean = abs(aspect / aspectRatio - 1) <= 0.05

    fun predict(features: GazeFeatures): GazePoint {
        val input = features.values()
        return GazePoint(
            input.indices.sumOf { input[it] * xWeights[it] },
            input.indices.sumOf { input[it] * yWeights[it] },
        )
    }

    companion object {
        private const val FEATURE_COUNT = 5

        fun fit(samples: List<CalibrationSample>, aspectRatio: Double): CalibrationProfile? {
            if (samples.map { it.target }.distinct().size != calibrationPoints.size) return null
            if (!aspectRatio.isFinite() || aspectRatio <= 0) return null
            val normal = Array(FEATURE_COUNT) { DoubleArray(FEATURE_COUNT + 2) }
            for ((features, target) in samples) {
                val values = features.values()
                if (!values.all(Double::isFinite)) return null
                for (row in values.indices) {
                    for (col in values.indices) normal[row][col] += values[row] * values[col]
                    normal[row][FEATURE_COUNT] += values[row] * target.x
                    normal[row][FEATURE_COUNT + 1] += values[row] * target.y
                }
            }

            // Regularize the slopes so similar eye and head samples cannot make the fit singular.
            for (i in 1 until FEATURE_COUNT) {
                normal[i][i] += samples.size * if (i <= 2) 0.00025 else 0.0025
            }
            solve(normal)

            val x = normal.map { it[FEATURE_COUNT] }
            val y = normal.map { it[FEATURE_COUNT + 1] }
            if (!x.all(Double::isFinite) || !y.all(Double::isFinite)) return null
            val result = CalibrationProfile(aspectRatio, x, y)
            val rms = sqrt(samples.map { (features, target) ->
                val error = result.predict(features).distanceTo(target)
                error * error
            }.average())
            return result.takeIf { rms <= 0.18 }
        }

        private fun solve(matrix: Array<DoubleArray>) {
            for (col in matrix.indices) {
                val pivot = (col until matrix.size).maxBy { abs(matrix[it][col]) }
                val row = matrix[pivot]
                matrix[pivot] = matrix[col]
                matrix[col] = row
                val divisor = row[col]
                for (j in col until row.size) row[j] /= divisor
                for (i in matrix.indices) {
                    if (i == col) continue
                    val factor = matrix[i][col]
                    for (j in col until row.size) matrix[i][j] -= factor * row[j]
                }
            }
        }
    }
}

internal val calibrationPoints = listOf(
    GazePoint(0.5, 0.5),
    GazePoint(0.16, 0.16),
    GazePoint(0.84, 0.16),
    GazePoint(0.84, 0.84),
    GazePoint(0.16, 0.84),
)

internal data class GazeTarget(
    val id: Int,
    val center: GazePoint,
    val width: Double,
    val height: Double,
) {
    fun distanceTo(point: GazePoint, widthPx: Double, heightPx: Double): Double = hypot(
        max(0.0, abs(point.x - center.x) - width / 2) * widthPx,
        max(0.0, abs(point.y - center.y) - height / 2) * heightPx,
    )
}

internal val validationTargets = listOf(
    GazeTarget(1, GazePoint(.30, .23), .15, .10),
    GazeTarget(2, GazePoint(.50, .23), .16, .10),
    GazeTarget(3, GazePoint(.70, .23), .15, .10),
    GazeTarget(4, GazePoint(.31, .47), .26, .14),
    GazeTarget(5, GazePoint(.66, .47), .30, .14),
    GazeTarget(6, GazePoint(.23, .74), .18, .13),
    GazeTarget(7, GazePoint(.50, .74), .23, .13),
    GazeTarget(8, GazePoint(.77, .74), .18, .13),
)

internal class GazePointer {
    private var smoothed: GazePoint? = null

    fun reset() {
        smoothed = null
    }

    fun update(
        raw: GazePoint,
        widthPx: Double,
        heightPx: Double,
        density: Double,
        targets: List<GazeTarget> = validationTargets,
    ): CursorReading {
        val point = smoothed?.let { previous ->
            GazePoint(previous.x + (raw.x - previous.x) * .35, previous.y + (raw.y - previous.y) * .35)
        } ?: raw
        smoothed = point
        val nearest = targets.map { it to it.distanceTo(point, widthPx, heightPx) }.sortedBy { it.second }
        val highlight = nearest.firstOrNull()?.let { (target, distance) ->
            val nextDistance = nearest.getOrNull(1)?.second ?: Double.POSITIVE_INFINITY
            target.takeIf { distance <= 12 * density && nextDistance - distance >= 8 * density }
        }
        return CursorReading(raw, highlight?.center ?: point, highlight?.id)
    }
}

internal data class CursorReading(val raw: GazePoint, val position: GazePoint, val highlightedId: Int?)

internal class FixationWindow {
    private var firstMs: Long? = null
    private var latestMs: Long? = null
    private var sampledMs: Long? = null
    var acceptedSamples: Int = 0
        private set

    // Hold briefly before sampling to give the user time to move to the next target.
    fun accept(timestampMs: Long, usable: Boolean): Boolean {
        val previous = latestMs
        if (!usable) {
            firstMs = null
            latestMs = null
            return false
        }
        if (previous != null && timestampMs <= previous) return false
        if (previous == null || timestampMs - previous > 350) firstMs = timestampMs
        latestMs = timestampMs
        val start = firstMs ?: timestampMs
        val last = sampledMs
        if (timestampMs - start < 600 || (last != null && timestampMs - last < 65)) return false
        sampledMs = timestampMs
        acceptedSamples++
        return true
    }
}
