package com.gazectrl.app

internal enum class ConfirmationMode { Wink, Dwell }

internal data class Confirmation(
    val selectedId: Int? = null,
    val longPressedId: Int? = null,
    val freezeCursor: Boolean = false,
    val dwellProgress: Float = 0f,
)

internal class GazeConfirmation {
    private var previousMs: Long? = null
    private var stableTarget: Int? = null
    private var stableSinceMs = 0L
    private var closedSinceMs: Long? = null
    private var frozenTarget: Int? = null
    private var winkSide: WinkSide? = null
    private var dwellMs = 0L
    private var wasOpen = false
    private var dwellSelected: Int? = null

    fun reset() {
        previousMs = null
        stableTarget = null
        closedSinceMs = null
        frozenTarget = null
        winkSide = null
        dwellMs = 0L
        wasOpen = false
        dwellSelected = null
    }

    fun update(
        timeMs: Long,
        mode: ConfirmationMode,
        highlightedId: Int?,
        activeIds: Set<Int>,
        leftBlink: Float,
        rightBlink: Float,
        allowRightWink: Boolean = false,
    ): Confirmation {
        val previous = previousMs
        if (previous != null && timeMs <= previous) return Confirmation()
        if (previous != null && timeMs - previous > MAX_FRAME_GAP_MS) reset()
        val interval = previousMs?.let { timeMs - it } ?: 0L
        previousMs = timeMs

        val open = leftBlink <= REOPEN_SCORE && rightBlink <= REOPEN_SCORE
        val closing = leftBlink >= CLOSE_SCORE || rightBlink >= CLOSE_SCORE
        val target = highlightedId?.takeIf { it in activeIds }

        return if (mode == ConfirmationMode.Wink) {
            wink(timeMs, open, closing, target, activeIds, leftBlink, rightBlink, allowRightWink)
        } else {
            dwell(timeMs, open, target, interval)
        }
    }

    private fun wink(
        timeMs: Long,
        open: Boolean,
        closing: Boolean,
        target: Int?,
        activeIds: Set<Int>,
        leftBlink: Float,
        rightBlink: Float,
        allowRightWink: Boolean,
    ): Confirmation {
        val closedAt = closedSinceMs
        if (closedAt != null) {
            if ((winkSide == WinkSide.Left && rightBlink >= OTHER_EYE_LIMIT) ||
                (winkSide == WinkSide.Right && leftBlink >= OTHER_EYE_LIMIT)
            ) winkSide = null
            if (!open) return Confirmation(freezeCursor = true)
            val targetId = frozenTarget?.takeIf {
                timeMs - closedAt in MIN_WINK_MS..MAX_WINK_MS && it in activeIds
            }
            val decision = when (winkSide) {
                WinkSide.Left -> Confirmation(selectedId = targetId)
                WinkSide.Right -> Confirmation(longPressedId = targetId.takeIf { allowRightWink })
                null -> Confirmation()
            }
            closedSinceMs = null
            frozenTarget = null
            winkSide = null
            stableTarget = null
            return decision
        }

        if (closing) {
            closedSinceMs = timeMs
            frozenTarget = stableTarget?.takeIf { it in activeIds && timeMs - stableSinceMs >= STABLE_MS }
            winkSide = when {
                leftBlink >= CLOSE_SCORE && rightBlink < OTHER_EYE_LIMIT -> WinkSide.Left
                allowRightWink && rightBlink >= CLOSE_SCORE && leftBlink < OTHER_EYE_LIMIT -> WinkSide.Right
                else -> null
            }
            return Confirmation(freezeCursor = true)
        }

        if (open) {
            if (target != stableTarget) stableSinceMs = timeMs
            stableTarget = target
        }
        return Confirmation()
    }

    private fun dwell(
        timeMs: Long,
        open: Boolean,
        target: Int?,
        interval: Long,
    ): Confirmation {
        if (!open) {
            val pausedAt = closedSinceMs ?: timeMs.also { closedSinceMs = it }
            if (timeMs - pausedAt > MAX_DWELL_BLINK_MS) dwellMs = 0
            wasOpen = false
            return Confirmation(freezeCursor = true, dwellProgress = dwellProgress())
        }
        closedSinceMs = null
        if (target != stableTarget) {
            stableTarget = target
            dwellMs = 0
            if (target != dwellSelected) dwellSelected = null
        } else if (target != null && wasOpen && target != dwellSelected) {
            dwellMs += interval
        }
        wasOpen = true

        if (target != null && target != dwellSelected && dwellMs >= DWELL_MS) {
            dwellSelected = target
            return Confirmation(selectedId = target, dwellProgress = 1f)
        }
        return Confirmation(dwellProgress = dwellProgress())
    }

    private fun dwellProgress() = (dwellMs.toFloat() / DWELL_MS).coerceIn(0f, 1f)

    private enum class WinkSide { Left, Right }

    companion object {
        private const val STABLE_MS = 120L
        private const val MIN_WINK_MS = 120L
        private const val MAX_WINK_MS = 750L
        private const val MAX_FRAME_GAP_MS = 250L
        private const val MAX_DWELL_BLINK_MS = 260L
        private const val DWELL_MS = 700L
        private const val CLOSE_SCORE = .65f
        private const val REOPEN_SCORE = .38f
        private const val OTHER_EYE_LIMIT = .5f
    }
}
