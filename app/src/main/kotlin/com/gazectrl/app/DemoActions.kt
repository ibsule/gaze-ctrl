package com.gazectrl.app

import android.content.Context

internal enum class DemoAction {
    SwipeLeft, SwipeUp, SwipeRight, ZoomOut, SwipeDown, ZoomIn, TileOptions, Disabled,
}

internal data class ActionSetup(
    val controls: List<DemoAction> = listOf(
        DemoAction.SwipeLeft, DemoAction.SwipeUp, DemoAction.SwipeRight,
        DemoAction.ZoomOut, DemoAction.SwipeDown, DemoAction.ZoomIn,
    ),
    val rightWinkEnabled: Boolean = true,
) {
    fun assign(slot: Int, action: DemoAction): ActionSetup {
        val updated = controls.toMutableList()
        val previousSlot = if (action == DemoAction.Disabled) -1 else controls.indexOf(action)
        if (previousSlot >= 0) updated[previousSlot] = controls[slot]
        updated[slot] = action
        return copy(controls = updated)
    }

    fun actionFor(targetId: Int) = controls.getOrNull(targetId - FIRST_ACTION_TARGET_ID)

    fun actionTargets() = controls.mapIndexedNotNull { index, action ->
        if (action == DemoAction.Disabled) null else GazeTarget(
            id = FIRST_ACTION_TARGET_ID + index,
            center = GazePoint(.19 + (index % 3) * .31, .72 + (index / 3) * .14),
            width = .26,
            height = .105,
        )
    }
}

internal const val DEMO_TILE_ID = 20
private const val FIRST_ACTION_TARGET_ID = 21

internal val demoTileTarget = GazeTarget(DEMO_TILE_ID, GazePoint(.5, .30), .46, .14)

internal data class DemoViewport(val row: Int = 3, val column: Int = 3, val zoomStep: Int = 4) {
    val zoomPercent get() = zoomStep * 25

    fun perform(action: DemoAction): DemoViewport = when (action) {
        DemoAction.SwipeLeft -> copy(column = (column + 1).coerceAtMost(6))
        DemoAction.SwipeRight -> copy(column = (column - 1).coerceAtLeast(0))
        DemoAction.SwipeUp -> copy(row = (row + 1).coerceAtMost(6))
        DemoAction.SwipeDown -> copy(row = (row - 1).coerceAtLeast(0))
        DemoAction.ZoomIn -> copy(zoomStep = (zoomStep + 1).coerceAtMost(8))
        DemoAction.ZoomOut -> copy(zoomStep = (zoomStep - 1).coerceAtLeast(3))
        DemoAction.TileOptions, DemoAction.Disabled -> this
    }
}

internal class ActionSetupStore(context: Context) {
    private val preferences = context.getSharedPreferences("gaze-actions", Context.MODE_PRIVATE)

    fun load(): ActionSetup {
        val defaults = ActionSetup()
        val controls = preferences.getString("controls", null)?.split(",")?.mapNotNull { name ->
            DemoAction.entries.firstOrNull { it.name == name }
        }
        return ActionSetup(
            controls = controls?.takeIf { it.size == defaults.controls.size } ?: defaults.controls,
            rightWinkEnabled = preferences.getBoolean("rightWink", defaults.rightWinkEnabled),
        )
    }

    fun save(setup: ActionSetup) {
        preferences.edit()
            .putString("controls", setup.controls.joinToString(",") { it.name })
            .putBoolean("rightWink", setup.rightWinkEnabled)
            .apply()
    }
}
