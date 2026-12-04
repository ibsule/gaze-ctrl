package com.gazectrl.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

internal fun DemoAction.label(): Int = when (this) {
    DemoAction.SwipeLeft -> R.string.swipe_left
    DemoAction.SwipeUp -> R.string.swipe_up
    DemoAction.SwipeRight -> R.string.swipe_right
    DemoAction.SwipeDown -> R.string.swipe_down
    DemoAction.ZoomIn -> R.string.zoom_in
    DemoAction.ZoomOut -> R.string.zoom_out
    DemoAction.TileOptions -> R.string.tile_options
    DemoAction.Disabled -> R.string.action_disabled
}

@Composable
internal fun DemoMap(viewport: DemoViewport, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier) {
        val pitch = 68.dp.toPx() * viewport.zoomStep / 4f
        val gap = 5.dp.toPx()
        val startX = center.x - (viewport.column + .5f) * pitch
        val startY = center.y - (viewport.row + .5f) * pitch
        clipRect {
            for (row in 0..6) {
                for (col in 0..6) {
                    drawRect(
                        color = when ((row * 5 + col * 3) % 4) {
                            0 -> colors.primaryContainer
                            1 -> colors.secondaryContainer
                            2 -> colors.tertiaryContainer
                            else -> colors.surfaceVariant
                        },
                        topLeft = Offset(startX + col * pitch + gap / 2, startY + row * pitch + gap / 2),
                        size = Size(pitch - gap, pitch - gap),
                    )
                }
            }
        }
    }
}

@Composable
internal fun ActionSetupDialog(setup: ActionSetup, onSave: (ActionSetup) -> Unit, onDismiss: () -> Unit) {
    var draft by remember(setup) { mutableStateOf(setup) }
    val slotLabels = listOf(R.string.slot_top_left, R.string.slot_top_center, R.string.slot_top_right,
        R.string.slot_bottom_left, R.string.slot_bottom_center, R.string.slot_bottom_right)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.customize_actions)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                draft.controls.forEachIndexed { index, action ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(slotLabels[index]), modifier = Modifier.weight(1f))
                        Box {
                            var expanded by remember { mutableStateOf(false) }
                            TextButton(onClick = { expanded = true }) { Text(stringResource(action.label())) }
                            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                DemoAction.entries.forEach { option ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(option.label())) },
                                        onClick = {
                                            draft = draft.assign(index, option)
                                            expanded = false
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.right_wink_long_press), modifier = Modifier.weight(1f))
                    Switch(checked = draft.rightWinkEnabled,
                        onCheckedChange = { draft = draft.copy(rightWinkEnabled = it) })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(draft) }) { Text(stringResource(R.string.save_actions)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel_calibration)) }
        },
    )
}
