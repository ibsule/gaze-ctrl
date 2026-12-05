package com.gazectrl.app

internal data class SwipeWindow(val packageName: String, val windowId: Int?)

internal class SwipeGate {
    private var window: SwipeWindow? = null
    private var lastFrameMs: Long? = null
    private var armedUntilMs: Long? = null
    private var changedAtMs = 0L

    val hasWindow: Boolean get() = window != null

    fun setWindow(next: SwipeWindow?, nowMs: Long): Boolean {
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
        armedUntilMs = null
    }

    fun canArm(nowMs: Long): Boolean = window != null && nowMs - changedAtMs >= 300 && isFresh(nowMs)

    fun arm(nowMs: Long): Boolean {
        if (!canArm(nowMs)) return false
        armedUntilMs = nowMs + 10_000
        return true
    }

    fun isArmed(nowMs: Long): Boolean =
        canArm(nowMs) && armedUntilMs?.let { nowMs < it } == true

    fun consume(nowMs: Long): Boolean {
        val permitted = isArmed(nowMs)
        armedUntilMs = null
        return permitted
    }

    private fun isFresh(nowMs: Long): Boolean =
        lastFrameMs?.let { nowMs - it in 0..250 } == true
}
