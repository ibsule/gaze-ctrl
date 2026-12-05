package com.gazectrl.app

internal data class GestureWindow(val packageName: String, val windowId: Int?)

internal enum class CrossAppAction(val swipeDirection: SwipeDirection? = null) {
    SwipeUp(SwipeDirection.Up),
    SwipeDown(SwipeDirection.Down),
    SwipeLeft(SwipeDirection.Left),
    SwipeRight(SwipeDirection.Right),
    Tap,
    LongPress,
}

internal class GestureGate {
    private var window: GestureWindow? = null
    private var lastFrameMs: Long? = null
    private var armedAction: CrossAppAction? = null
    private var armedUntilMs = 0L
    private var changedAtMs = 0L

    val hasWindow: Boolean get() = window != null

    fun setWindow(next: GestureWindow?, nowMs: Long): Boolean {
        // Android hides window IDs from services that cannot read window contents.
        // Treat each event without an ID as a possible transition, even in the same app.
        if (window == next && (next == null || next.windowId != null)) return false
        window = next
        changedAtMs = nowMs
        clearTracking()
        return true
    }

    fun track(nowMs: Long) {
        if (window != null) lastFrameMs = nowMs
    }

    fun clearTracking() {
        lastFrameMs = null
        armedAction = null
    }

    fun canArm(nowMs: Long): Boolean = window != null && nowMs - changedAtMs >= 300 && isFresh(nowMs)

    fun arm(action: CrossAppAction, nowMs: Long): Boolean {
        if (!canArm(nowMs) || actionAt(nowMs) != null) return false
        armedAction = action
        armedUntilMs = nowMs + 10_000
        return true
    }

    fun actionAt(nowMs: Long): CrossAppAction? =
        armedAction?.takeIf { nowMs < armedUntilMs && canArm(nowMs) }

    fun consume(nowMs: Long): CrossAppAction? {
        val permitted = actionAt(nowMs)
        armedAction = null
        return permitted
    }

    private fun isFresh(nowMs: Long): Boolean =
        lastFrameMs?.let { nowMs - it in 0..250 } == true
}
