// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui.chrome

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CropSquare
import androidx.compose.material.icons.outlined.FilterNone
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.droid.wayfinder.ui.ActionTooltip
import com.droid.wayfinder.ui.browser.keyboardFocusableItem
import com.droid.wayfinder.ui.hoverHighlight
import com.droid.wayfinder.ui.list.awaitAnyDown
import com.droid.wayfinder.ui.list.mouseGestures

/** What the title bar can do with its window. The window host implements it. */
interface WindowActions {
    /** Hands the pointer to the desktop, which moves the window until the button is released. */
    fun startMove()
    fun toggleMaximized()
    fun minimize()
    fun close()

    /** Opens the desktop's own window menu where the mouse was last pressed. */
    fun showMenu()
}

/** The state of a window whose title bar Wayfinder draws. */
data class WindowControls(val maximized: Boolean, val canMinimize: Boolean, val canMaximize: Boolean, val actions: WindowActions)

/** This window's controls, or null while the desktop draws the title bar or shows none (Hyprland). */
val LocalWindowControls = staticCompositionLocalOf<WindowControls?> { null }

// ── Control Panel ──────────────────────────────────────────────────────────
/** Empty space always left before the window buttons, to drag the window by. */
private val DRAG_SPACE = 40.dp
private val WINDOW_BUTTON_WIDTH = 40.dp

/** How far the pointer moves with the button held before the window moves with it. */
private val DRAG_START = 4.dp

/** The empty part of the title bar: drag to move the window, double-click to maximise, right-click for its menu. */
@Composable
internal fun WindowDragArea(controls: WindowControls, modifier: Modifier = Modifier) {
    val current by rememberUpdatedState(controls)
    Box(
        modifier.pointerInput(Unit) {
            var lastClickMs = -10_000L
            awaitEachGesture {
                val down = awaitAnyDown(requireUnconsumed = true)
                val pressed = currentEvent.buttons
                if (pressed.isSecondaryPressed) {
                    current.actions.showMenu()
                    return@awaitEachGesture
                }
                if (!pressed.isPrimaryPressed) return@awaitEachGesture
                if (down.uptimeMillis - lastClickMs <= viewConfiguration.doubleTapTimeoutMillis) {
                    lastClickMs = -10_000L
                    if (current.canMaximize) current.actions.toggleMaximized()
                    return@awaitEachGesture
                }
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        lastClickMs = down.uptimeMillis
                        break
                    }
                    if ((change.position - down.position).getDistance() > DRAG_START.toPx()) {
                        current.actions.startMove()
                        break
                    }
                }
            }
        },
    )
}

/** Minimise, maximise and close at the end of the title bar, with [DRAG_SPACE] before them. */
@Composable
internal fun WindowButtons(controls: WindowControls) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(DRAG_SPACE))
        if (controls.canMinimize) WindowButton("Minimise", Icons.Outlined.Remove) { controls.actions.minimize() }
        if (controls.canMaximize) {
            WindowButton(if (controls.maximized) "Restore" else "Maximise", if (controls.maximized) Icons.Outlined.FilterNone else Icons.Outlined.CropSquare) {
                controls.actions.toggleMaximized()
            }
        }
        WindowButton("Close", Icons.Filled.Close, hover = cs.error, hoverContent = cs.onError) { controls.actions.close() }
        Spacer(Modifier.width(4.dp))
    }
}

@Composable
private fun WindowButton(
    label: String,
    icon: ImageVector,
    hover: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
    hoverContent: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    ActionTooltip(label) {
        Box(
            Modifier.width(WINDOW_BUTTON_WIDTH).fillMaxHeight()
                .keyboardFocusableItem(shape = CircleShape, onActivate = { _, _ -> onClick() })
                .hoverable(source)
                .mouseGestures(label, role = Role.Button, contentDescription = label, onClickLabel = label, onClick = { _, _, _ -> onClick() }),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(28.dp).clip(CircleShape).hoverHighlight(hover, CircleShape, source = source), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(if (icon == Icons.Outlined.Remove || icon == Icons.Filled.Close) 18.dp else 14.dp), tint = if (hovered) hoverContent else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
