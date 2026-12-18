// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.browse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabTransferTest {

    @Test
    fun inStripDragMathTracksContinuouslyWithZeroSwapJumpInLtrAndRtl() {
        val tabW = 160f
        val count = 4

        // Grabbing tab 1 at grabOffset = 40px inside tab 1 (so pointer starts at 160 + 40 = 200px).
        val startLeft = TabStripDragMath.clampedDraggedLeftPx(
            pointerContentX = 200f,
            grabOffsetPx = 40f,
            tabWidthPx = tabW,
            tabCount = count,
        )
        assertEquals(160f, startLeft, 0.01f)
        assertEquals(0f, TabStripDragMath.draggedTabTranslationPx(startLeft, slotIndex = 1, tabWidthPx = tabW, tabCount = count, isRtl = false), 0.01f)

        // Dragging right by +96px (pointer = 296px -> clampedLeft = 256px, +96px > 0.54 * 160 = 86.4px).
        val draggedLeft = TabStripDragMath.clampedDraggedLeftPx(296f, 40f, tabW, count)
        assertEquals(256f, draggedLeft, 0.01f)
        val transBeforeSwap = TabStripDragMath.draggedTabTranslationPx(draggedLeft, slotIndex = 1, tabWidthPx = tabW, tabCount = count, isRtl = false)
        assertEquals(96f, transBeforeSwap, 0.01f)

        val newSlot = TabStripDragMath.targetReorderIndex(
            clampedLeftPx = draggedLeft,
            tabWidthPx = tabW,
            tabCount = count,
            currentIndex = 1,
            isRtl = false,
        )
        assertEquals(2, newSlot)

        // After swapping from slot 1 -> slot 2, slotLeftPx(2) + transAfterSwap MUST equal slotLeftPx(1) + transBeforeSwap (zero visual jump!).
        val transAfterSwap = TabStripDragMath.draggedTabTranslationPx(draggedLeft, slotIndex = 2, tabWidthPx = tabW, tabCount = count, isRtl = false)
        assertEquals(-64f, transAfterSwap, 0.01f)
        val visualBefore = TabStripDragMath.slotLeftPx(1, tabW, count, isRtl = false) + transBeforeSwap
        val visualAfter = TabStripDragMath.slotLeftPx(2, tabW, count, isRtl = false) + transAfterSwap
        assertEquals(visualBefore, visualAfter, 0.01f)

        // Clamping prevents overshooting past index 0 or index (count - 1).
        assertEquals(0f, TabStripDragMath.clampedDraggedLeftPx(-500f, 40f, tabW, count), 0.01f)
        assertEquals(480f, TabStripDragMath.clampedDraggedLeftPx(2000f, 40f, tabW, count), 0.01f)

        // RTL layout: index 0 is on the right ((4 - 1 - 0) * 160 = 480px), index 3 is on the left (0px).
        assertEquals(480f, TabStripDragMath.slotLeftPx(0, tabW, count, isRtl = true), 0.01f)
        assertEquals(0f, TabStripDragMath.slotLeftPx(3, tabW, count, isRtl = true), 0.01f)
        // Dragging leftward in RTL (toward x = 0) advances toward higher tab indices!
        assertEquals(
            3,
            TabStripDragMath.targetReorderIndex(clampedLeftPx = 10f, tabWidthPx = tabW, tabCount = count, currentIndex = 1, isRtl = true),
        )
        val rtlTrans1 = TabStripDragMath.draggedTabTranslationPx(200f, slotIndex = 1, tabWidthPx = tabW, tabCount = count, isRtl = true)
        val rtlTrans2 = TabStripDragMath.draggedTabTranslationPx(200f, slotIndex = 2, tabWidthPx = tabW, tabCount = count, isRtl = true)
        assertEquals(
            TabStripDragMath.slotLeftPx(1, tabW, count, isRtl = true) + rtlTrans1,
            TabStripDragMath.slotLeftPx(2, tabW, count, isRtl = true) + rtlTrans2,
            0.01f,
        )
    }

    @Test
    fun mergeInsertionIndexCoversStartMiddleAndEndInLtrAndRtl() {
        val tabW = 150f
        // 3 existing tabs -> valid insertion slots are 0, 1, 2, 3.
        assertEquals(0, TabStripDragMath.mergeInsertionIndex(pointerContentX = 10f, tabWidthPx = tabW, visibleTabCount = 3, isRtl = false))
        assertEquals(1, TabStripDragMath.mergeInsertionIndex(pointerContentX = 140f, tabWidthPx = tabW, visibleTabCount = 3, isRtl = false))
        assertEquals(2, TabStripDragMath.mergeInsertionIndex(pointerContentX = 290f, tabWidthPx = tabW, visibleTabCount = 3, isRtl = false))
        assertEquals(3, TabStripDragMath.mergeInsertionIndex(pointerContentX = 500f, tabWidthPx = tabW, visibleTabCount = 3, isRtl = false))
        assertEquals(0, TabStripDragMath.mergeInsertionIndex(pointerContentX = 100f, tabWidthPx = tabW, visibleTabCount = 0, isRtl = false))

        // RTL: near right edge (x = 440 out of 450) is slot 0; near left edge (x = 10) is slot 3.
        assertEquals(0, TabStripDragMath.mergeInsertionIndex(pointerContentX = 440f, tabWidthPx = tabW, visibleTabCount = 3, isRtl = true))
        assertEquals(3, TabStripDragMath.mergeInsertionIndex(pointerContentX = 10f, tabWidthPx = tabW, visibleTabCount = 3, isRtl = true))
    }

    @Test
    fun tearPolicyBlocksPickerSingleWindowSelfTearAndActiveOpsDrain() {
        // Picker windows can never tear tabs out.
        assertFalse(TabStripDragMath.canTearTabOut(tabCount = 3, isPickerWindow = true, hasActiveFileOps = false, otherWindowCount = 2, connectedDisplayCount = 2))

        // Multi-tab normal window can always tear out.
        assertTrue(TabStripDragMath.canTearTabOut(tabCount = 2, isPickerWindow = false, hasActiveFileOps = true, otherWindowCount = 0, connectedDisplayCount = 1))

        // Single-tab normal window on 1 display with 0 other windows CANNOT pointlessly tear into a duplicate window.
        assertFalse(TabStripDragMath.canTearTabOut(tabCount = 1, isPickerWindow = false, hasActiveFileOps = false, otherWindowCount = 0, connectedDisplayCount = 1))

        // Single-tab normal window CAN tear when another Wayfinder window is open (to merge) OR when a second display is connected!
        assertTrue(TabStripDragMath.canTearTabOut(tabCount = 1, isPickerWindow = false, hasActiveFileOps = false, otherWindowCount = 1, connectedDisplayCount = 1))
        assertTrue(TabStripDragMath.canTearTabOut(tabCount = 1, isPickerWindow = false, hasActiveFileOps = false, otherWindowCount = 0, connectedDisplayCount = 2))

        // Single-tab window with active file operations CANNOT close itself by tearing its only tab away.
        assertFalse(TabStripDragMath.canTearTabOut(tabCount = 1, isPickerWindow = false, hasActiveFileOps = true, otherWindowCount = 2, connectedDisplayCount = 2))

        // Single-tab window in dual-pane mode (with a live right pane) CAN tear out because the right pane remains!
        assertTrue(
            TabStripDragMath.canTearTabOut(
                tabCount = 1,
                isPickerWindow = false,
                hasActiveFileOps = false,
                otherWindowCount = 0,
                connectedDisplayCount = 1,
                hasDualPaneSecondary = true,
            ),
        )
    }

    @Test
    fun detachThresholdAndEdgeAutoScrollBehaveAccurately() {
        // Inside strip bounds -> false
        assertFalse(TabStripDragMath.shouldDetachFromStrip(120f, 24f, stripViewportWidthPx = 600f, stripHeightPx = 48f, verticalSlopPx = 32f, horizontalSlopPx = 56f))
        // Pulled downward past 48 + 32 = 80px -> true
        assertTrue(TabStripDragMath.shouldDetachFromStrip(120f, 88f, stripViewportWidthPx = 600f, stripHeightPx = 48f, verticalSlopPx = 32f, horizontalSlopPx = 56f))
        // Pulled upward above -32px -> true
        assertTrue(TabStripDragMath.shouldDetachFromStrip(120f, -40f, stripViewportWidthPx = 600f, stripHeightPx = 48f, verticalSlopPx = 32f, horizontalSlopPx = 56f))
        // Pulled far horizontally past strip ends -> true
        assertTrue(TabStripDragMath.shouldDetachFromStrip(670f, 24f, stripViewportWidthPx = 600f, stripHeightPx = 48f, verticalSlopPx = 32f, horizontalSlopPx = 56f))

        // Auto-scroll speed: 0 in center, negative near left edge, positive near right edge.
        assertEquals(0f, TabStripDragMath.autoScrollSpeedPxPerSec(250f, viewportWidthPx = 500f, edgeZonePx = 40f, maxSpeedPxPerSec = 600f), 0.01f)
        assertTrue(TabStripDragMath.autoScrollSpeedPxPerSec(8f, viewportWidthPx = 500f, edgeZonePx = 40f, maxSpeedPxPerSec = 600f) < -100f)
        assertTrue(TabStripDragMath.autoScrollSpeedPxPerSec(492f, viewportWidthPx = 500f, edgeZonePx = 40f, maxSpeedPxPerSec = 600f) > 100f)
    }

    @Test
    fun rtlMergeInsertionSlotIsStableWhenThePreviewTabRenders() {
        // RTL mergeInsertionIndex remains slot-stable when MergePreviewTab expands strip content leftward by tabW!
        val tabW = 200f
        // 2-tab RTL strip anchored at rightX = 1000f:
        // Frame 1 (no preview): originX = 600f, width = 400f. Pointer at rootX = 750f -> contentX = 150f -> slot 1.
        val slotBeforePreview = TabStripDragMath.mergeInsertionIndex(
            pointerContentX = 750f - 600f,
            tabWidthPx = tabW,
            visibleTabCount = 2,
            isRtl = true,
            hasPreviewSlot = false,
            renderedContentWidthPx = 400f,
        )
        // Frame 2 (preview rendered): originX shifts left by 200f to 400f, width grows to 600f. Same rootX = 750f -> slot 1!
        val slotAfterPreview = TabStripDragMath.mergeInsertionIndex(
            pointerContentX = 750f - 400f,
            tabWidthPx = tabW,
            visibleTabCount = 2,
            isRtl = true,
            hasPreviewSlot = true,
            renderedContentWidthPx = 600f,
        )
        assertEquals(1, slotBeforePreview)
        assertEquals("RTL merge insertion slot must not shift by -1 when MergePreviewTab renders", 1, slotAfterPreview)
    }
}
