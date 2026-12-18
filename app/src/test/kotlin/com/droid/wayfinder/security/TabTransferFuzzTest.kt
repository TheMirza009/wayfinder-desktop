// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.security

import com.droid.wayfinder.data.browse.TabStripDragMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fuzzes tab-drag math under degenerate inputs (NaN, Infinity, negative widths, huge counts). */
class TabTransferFuzzTest {
    private val k = FuzzKit

    @Test
    fun dragMathNeverThrowsOrProducesOutOfBoundsIndicesOnDegenerateFloats() {
        val edgeFloats = floatArrayOf(
            0f, -0f, 1f, -1f, 0.0001f, -999999f, 999999f,
            Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.MAX_VALUE, -Float.MAX_VALUE,
        )
        k.run("TabStripDragMath", 4_000, { r -> "${r.nextInt()}" }, emptyList()) { seedStr ->
            val h = seedStr.hashCode()
            val px = edgeFloats[h.mod(edgeFloats.size)]
            val grab = edgeFloats[(h ushr 3).mod(edgeFloats.size)]
            val tabW = edgeFloats[(h ushr 6).mod(edgeFloats.size)]
            val count = (h ushr 9).mod(25) - 5 // includes negative and zero counts!
            val rtl = (h and 1) == 0

            val clamped = TabStripDragMath.clampedDraggedLeftPx(px, grab, tabW, count)
            assertTrue("clampedDraggedLeftPx must be finite, got $clamped", clamped.isFinite() && clamped >= 0f)

            val reorderIdx = TabStripDragMath.targetReorderIndex(clamped, tabW, count, currentIndex = 0, isRtl = rtl)
            if (count > 0) {
                assertTrue("reorderIdx $reorderIdx out of 0..<${count}", reorderIdx in 0 until count)
            } else {
                assertEquals(0, reorderIdx)
            }

            val mergeIdx = TabStripDragMath.mergeInsertionIndex(px, tabW, count, rtl)
            val maxMerge = count.coerceAtLeast(0)
            assertTrue("mergeIdx $mergeIdx out of 0..$maxMerge", mergeIdx in 0..maxMerge)

            val speed = TabStripDragMath.autoScrollSpeedPxPerSec(px, tabW, grab, 600f)
            assertTrue("autoScrollSpeed must be finite, got $speed", speed.isFinite())
        }
    }
}
