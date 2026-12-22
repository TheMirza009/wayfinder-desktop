// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform.kdt

import org.jetbrains.desktop.linux.PointerShape
import org.jetbrains.desktop.linux.WindowResizeEdge

/**
 * The window edge or corner that a pointer at [x], [y] resizes, or null inside the window. The window is [width] by
 * [height]; the pointer can be outside it, on its transparent margin. Within [corner] of a corner, that corner.
 */
internal fun resizeEdge(x: Double, y: Double, width: Double, height: Double, corner: Double): WindowResizeEdge? {
    if (x >= 0 && y >= 0 && x < width && y < height) return null
    val left = x < corner
    val right = x >= width - corner
    val top = y < corner
    val bottom = y >= height - corner
    return when {
        top && left -> WindowResizeEdge.TopLeft
        top && right -> WindowResizeEdge.TopRight
        bottom && left -> WindowResizeEdge.BottomLeft
        bottom && right -> WindowResizeEdge.BottomRight
        top -> WindowResizeEdge.Top
        bottom -> WindowResizeEdge.Bottom
        left -> WindowResizeEdge.Left
        else -> WindowResizeEdge.Right
    }
}

internal fun WindowResizeEdge.pointerShape(): PointerShape = when (this) {
    WindowResizeEdge.Top, WindowResizeEdge.Bottom -> PointerShape.NsResize
    WindowResizeEdge.Left, WindowResizeEdge.Right -> PointerShape.EwResize
    WindowResizeEdge.TopLeft, WindowResizeEdge.BottomRight -> PointerShape.NwseResize
    WindowResizeEdge.TopRight, WindowResizeEdge.BottomLeft -> PointerShape.NeswResize
}
