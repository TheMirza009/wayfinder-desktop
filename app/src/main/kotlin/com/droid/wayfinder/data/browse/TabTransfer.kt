// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.browse
import kotlin.math.ceil
import kotlin.math.floor

/** Pure Chrome-style tab strip drag, slot-swap, tear-threshold, and auto-scroll math. */
object TabStripDragMath {

    /**
     * Computes the clamped physical left coordinate (`[0, (tabCount - 1) * tabWidthPx]`) of the dragged tab
     * inside the strip content row so the tab tracks the pointer 1:1 without overlapping the `+` button.
     */
    fun clampedDraggedLeftPx(
        pointerContentX: Float,
        grabOffsetPx: Float,
        tabWidthPx: Float,
        tabCount: Int,
    ): Float {
        if (tabCount <= 1 || !tabWidthPx.isFinite() || tabWidthPx <= 0f) return 0f
        val safePointer = if (pointerContentX.isFinite()) pointerContentX else 0f
        val safeGrab = if (grabOffsetPx.isFinite()) grabOffsetPx.coerceIn(0f, tabWidthPx) else 0f
        val maxLeft = ((tabCount - 1).toFloat() * tabWidthPx).takeIf { it.isFinite() && it >= 0f } ?: return 0f
        val raw = safePointer - safeGrab
        if (!raw.isFinite()) return 0f
        return raw.coerceIn(0f, maxLeft)
    }

    /** Physical left X of logical tab [index] inside a [tabCount]-item strip of uniform [tabWidthPx]. */
    fun slotLeftPx(
        index: Int,
        tabWidthPx: Float,
        tabCount: Int,
        isRtl: Boolean,
    ): Float {
        if (tabCount <= 0 || !tabWidthPx.isFinite() || tabWidthPx <= 0f) return 0f
        val clamped = index.coerceIn(0, tabCount - 1)
        val visualSlot = if (isRtl) (tabCount - 1 - clamped) else clamped
        return (visualSlot * tabWidthPx).takeIf { it.isFinite() } ?: 0f
    }

    /**
     * Physical `graphicsLayer.translationX` for the dragged tab at logical [slotIndex].
     * Because `slotLeftPx(newSlot) + translation(newSlot) == clampedLeftPx`, swapping indices produces zero visual jump.
     */
    fun draggedTabTranslationPx(
        clampedLeftPx: Float,
        slotIndex: Int,
        tabWidthPx: Float,
        tabCount: Int,
        isRtl: Boolean,
    ): Float {
        if (!clampedLeftPx.isFinite()) return 0f
        val diff = clampedLeftPx - slotLeftPx(slotIndex, tabWidthPx, tabCount, isRtl)
        return if (diff.isFinite()) diff else 0f
    }

    /**
     * Target logical index (`0..<tabCount`) for an in-strip reorder with directional [hysteresisFraction]
     * (`> 0.5f`) so hovering on a midpoint boundary never oscillates between adjacent slots.
     */
    fun targetReorderIndex(
        clampedLeftPx: Float,
        tabWidthPx: Float,
        tabCount: Int,
        currentIndex: Int,
        isRtl: Boolean,
        hysteresisFraction: Float = 0.54f,
    ): Int {
        if (tabCount <= 1 || !tabWidthPx.isFinite() || tabWidthPx <= 0f || !clampedLeftPx.isFinite()) return 0
        val cur = currentIndex.coerceIn(0, tabCount - 1)
        val curVisual = if (isRtl) (tabCount - 1 - cur) else cur
        val maxVisual = (tabCount - 1).toFloat()
        val rawVisual = (clampedLeftPx / tabWidthPx).let { if (it.isFinite()) it.coerceIn(0f, maxVisual) else curVisual.toFloat() }
        val h = if (hysteresisFraction.isFinite()) hysteresisFraction.coerceIn(0.5f, 0.9f) else 0.54f
        val margin = 1f - h
        val nextVisual = when {
            rawVisual > curVisual -> floor((rawVisual + margin).toDouble()).toInt()
            rawVisual < curVisual -> ceil((rawVisual - margin).toDouble()).toInt()
            else -> curVisual
        }.coerceIn(0, tabCount - 1)
        return if (isRtl) (tabCount - 1 - nextVisual) else nextVisual
    }

    /**
     * Computes the insertion slot (`0..visibleTabCount`) when hovering a detached tab over a window's tab strip.
     *
     * In [isRtl], rendering a live preview tab inside a right-aligned strip expands the content `Row` leftward by
     * one tab width; passing [renderedContentWidthPx] (or [hasPreviewSlot]) keeps the RTL strip's right-edge origin
     * invariant so the preview never jumps by one slot after appearing.
     */
    fun mergeInsertionIndex(
        pointerContentX: Float,
        tabWidthPx: Float,
        visibleTabCount: Int,
        isRtl: Boolean,
        hasPreviewSlot: Boolean = false,
        renderedContentWidthPx: Float = Float.NaN,
    ): Int {
        if (visibleTabCount <= 0 || !tabWidthPx.isFinite() || tabWidthPx <= 0f || !pointerContentX.isFinite()) return 0
        val fallbackSlots = if (isRtl && hasPreviewSlot) visibleTabCount + 1 else visibleTabCount
        val totalW = if (renderedContentWidthPx.isFinite() && renderedContentWidthPx > 0f) {
            renderedContentWidthPx
        } else {
            fallbackSlots * tabWidthPx
        }
        if (!totalW.isFinite() || totalW <= 0f) return 0
        val effectiveX = if (isRtl) (totalW - pointerContentX) else pointerContentX
        val raw = (effectiveX / tabWidthPx) + 0.5f
        if (!raw.isFinite()) return 0
        return floor(raw.toDouble()).toInt().coerceIn(0, visibleTabCount)
    }

    /**
     * True when the pointer has pulled outside the magnetic tab-strip zone and should detach into window tear/merge mode.
     */
    fun shouldDetachFromStrip(
        pointerStripX: Float,
        pointerStripY: Float,
        stripViewportWidthPx: Float,
        stripHeightPx: Float,
        verticalSlopPx: Float,
        horizontalSlopPx: Float,
    ): Boolean {
        if (!pointerStripX.isFinite() || !pointerStripY.isFinite()) return false
        val vSlop = if (verticalSlopPx.isFinite()) verticalSlopPx.coerceAtLeast(8f) else 32f
        val hSlop = if (horizontalSlopPx.isFinite()) horizontalSlopPx.coerceAtLeast(16f) else 56f
        val w = if (stripViewportWidthPx.isFinite()) stripViewportWidthPx.coerceAtLeast(0f) else 0f
        val h = if (stripHeightPx.isFinite()) stripHeightPx.coerceAtLeast(0f) else 0f
        if (pointerStripY < -vSlop || pointerStripY > h + vSlop) return true
        if (pointerStripX < -hSlop || pointerStripX > w + hSlop) return true
        return false
    }

    /**
     * Policy guard determining whether a tab in a window can detach from its strip:
     *  - Picker windows (`GET_CONTENT` / `OPEN_DOCUMENT` / `CREATE_DOCUMENT`) never tear tabs out.
     *  - Multi-tab windows and dual-pane windows (which retain their second pane) can always tear out.
     *  - Single-tab windows with active background file operations never drain their last tab (preserving `viewModelScope`).
     *  - Single-tab windows can detach ONLY when another Wayfinder window exists (to merge) or another display is connected.
     */
    fun canTearTabOut(
        tabCount: Int,
        isPickerWindow: Boolean,
        hasActiveFileOps: Boolean,
        otherWindowCount: Int,
        connectedDisplayCount: Int,
        hasDualPaneSecondary: Boolean = false,
    ): Boolean {
        if (isPickerWindow || tabCount <= 0) return false
        if (tabCount > 1 || hasDualPaneSecondary) return true
        if (hasActiveFileOps) return false
        return otherWindowCount > 0 || connectedDisplayCount > 1
    }

    /** Smooth quadratic edge auto-scroll velocity (px/sec) for overflowing horizontal tab strips. */
    fun autoScrollSpeedPxPerSec(
        pointerViewportX: Float,
        viewportWidthPx: Float,
        edgeZonePx: Float,
        maxSpeedPxPerSec: Float,
    ): Float {
        if (!pointerViewportX.isFinite() || !viewportWidthPx.isFinite() || !edgeZonePx.isFinite() || !maxSpeedPxPerSec.isFinite()) {
            return 0f
        }
        if (viewportWidthPx <= 0f || edgeZonePx <= 0f || maxSpeedPxPerSec <= 0f) return 0f
        val zone = edgeZonePx.coerceAtMost(viewportWidthPx / 2f)
        if (zone <= 0f) return 0f
        return when {
            pointerViewportX < zone -> {
                val t = ((zone - pointerViewportX) / zone).coerceIn(0f, 1f)
                -(t * t * maxSpeedPxPerSec)
            }
            pointerViewportX > viewportWidthPx - zone -> {
                val t = ((pointerViewportX - (viewportWidthPx - zone)) / zone).coerceIn(0f, 1f)
                t * t * maxSpeedPxPerSec
            }
            else -> 0f
        }.let { if (it.isFinite()) it else 0f }
    }
}
