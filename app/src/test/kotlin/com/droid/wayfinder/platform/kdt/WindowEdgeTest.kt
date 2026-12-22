// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform.kdt

import org.jetbrains.desktop.linux.WindowResizeEdge
import org.junit.Assert.assertEquals
import org.junit.Test

/** Which edge or corner of the window a pointer on its margin resizes (BT-057). */
class WindowEdgeTest {
    private fun edge(x: Double, y: Double) = resizeEdge(x, y, width = 100.0, height = 80.0, corner = 16.0)

    @Test fun insideTheWindowResizesNothing() {
        listOf(50.0 to 40.0, 0.0 to 0.0, 99.9 to 79.9).forEach { (x, y) -> assertEquals("$x, $y", null, edge(x, y)) }
    }

    @Test fun theSides() {
        assertEquals(WindowResizeEdge.Left, edge(-1.0, 40.0))
        assertEquals(WindowResizeEdge.Top, edge(50.0, -1.0))
        assertEquals(WindowResizeEdge.Right, edge(100.0, 40.0))
        assertEquals(WindowResizeEdge.Bottom, edge(50.0, 80.0))
    }

    @Test fun theCornersFromBothOfTheirSides() {
        assertEquals(WindowResizeEdge.TopLeft, edge(5.0, -1.0))
        assertEquals(WindowResizeEdge.TopLeft, edge(-1.0, 5.0))
        assertEquals(WindowResizeEdge.TopRight, edge(95.0, -1.0))
        assertEquals(WindowResizeEdge.TopRight, edge(100.0, 5.0))
        assertEquals(WindowResizeEdge.BottomLeft, edge(5.0, 80.0))
        assertEquals(WindowResizeEdge.BottomLeft, edge(-1.0, 75.0))
        assertEquals(WindowResizeEdge.BottomRight, edge(95.0, 80.0))
        assertEquals(WindowResizeEdge.BottomRight, edge(100.0, 75.0))
    }
}
