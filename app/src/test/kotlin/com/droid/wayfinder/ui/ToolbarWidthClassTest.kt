// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.ui.unit.dp
import com.droid.wayfinder.ui.chrome.RECENTS_INLINE_CATEGORY_MIN_WIDTH_DP
import com.droid.wayfinder.ui.chrome.toolbarWidthClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The toolbar is rebuilt only at its breakpoints, and looks as it did at every width between them (BT-063). */
class ToolbarWidthClassTest {
    // Every width the toolbar, the selection bar and the Recents filters compare with.
    private val breakpoints = listOf(360f, 440f, 480f, 600f, 760f, 960f, 1000f, RECENTS_INLINE_CATEGORY_MIN_WIDTH_DP, 1120f, 1160f)

    @Test fun theClassComparesWithEveryBreakpointLikeTheWidth() {
        // A class sits 0.5 dp above its breakpoint, so no other breakpoint may be that close.
        assertTrue(breakpoints.sorted().zipWithNext().all { (a, b) -> b - a > 0.5f })
        val classes = HashSet<Float>()
        for (step in 300 * 4..1300 * 4) {
            val width = (step / 4f).dp
            val rounded = toolbarWidthClass(width, 1f)
            classes += rounded.value
            breakpoints.forEach { b ->
                assertEquals("$width against $b", width.compareTo(b.dp).coerceIn(-1, 1), rounded.compareTo(b.dp).coerceIn(-1, 1))
            }
        }
        // Below the first one, and at and above each.
        assertEquals(1 + 2 * breakpoints.size, classes.size)
    }
}
