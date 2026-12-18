// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.droid.wayfinder.data.browse.AnimationKind
import com.droid.wayfinder.data.browse.UiPrefs
import kotlin.math.roundToInt

/** Look-and-feel preferences of every window (SharedUi.uiPrefs), provided by Main.kt. Tests get the defaults. */
val LocalUiPrefs = compositionLocalOf { UiPrefs() }

// ── Control Panel ──────────────────────────────────────────────────────────
private const val HOVER_IN_MS = 60
private const val HOVER_OUT_MS = 110

/**
 * Hover highlight behind the content: [color] fades in while the pointer is over the element and [enabled] is true,
 * and fades out otherwise. The fade is read only while drawing, so it never recomposes. Immediate when hover
 * animations are off.
 */
fun Modifier.hoverHighlight(color: Color, shape: Shape, enabled: Boolean = true, source: InteractionSource? = null): Modifier =
    this then HoverHighlightElement(color, shape, enabled, source)

// [source], when given, is another element's hover state (for a highlight drawn behind or inside a larger hover area).
private data class HoverHighlightElement(val color: Color, val shape: Shape, val enabled: Boolean, val source: InteractionSource?) :
    ModifierNodeElement<HoverHighlightNode>() {
    override fun create() = HoverHighlightNode(color, shape, enabled, source)
    override fun update(node: HoverHighlightNode) = node.update(color, shape, enabled, source)
}

private class HoverHighlightNode(
    private var color: Color, private var shape: Shape, private var enabled: Boolean, private var source: InteractionSource?,
) : Modifier.Node(), PointerInputModifierNode, DrawModifierNode, CompositionLocalConsumerModifierNode {
    private var watcher: Job? = null
    private val alpha = mutableFloatStateOf(0f)
    private var hovered = false
    private var fade: Job? = null
    private var outline: Outline? = null
    private var outlineSize = Size.Unspecified
    private var outlineDirection = LayoutDirection.Ltr

    override fun onAttach() = watchSource()

    override fun onDetach() {
        watcher?.cancel()
    }

    private fun watchSource() {
        watcher?.cancel()
        val observed = source ?: return
        watcher = coroutineScope.launch {
            observed.interactions.collect {
                when (it) {
                    is HoverInteraction.Enter -> { hovered = true; retarget() }
                    is HoverInteraction.Exit -> { hovered = false; retarget() }
                }
            }
        }
    }

    fun update(color: Color, shape: Shape, enabled: Boolean, source: InteractionSource?) {
        if (source != this.source) {
            this.source = source
            watchSource()
        }
        if (shape != this.shape) outline = null
        if (color != this.color || shape != this.shape) invalidateDraw()
        this.color = color
        this.shape = shape
        if (enabled != this.enabled) {
            this.enabled = enabled
            retarget()
        }
    }

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (pass != PointerEventPass.Main || source != null) return
        when (pointerEvent.type) {
            PointerEventType.Enter -> { hovered = true; retarget() }
            PointerEventType.Exit -> { hovered = false; retarget() }
        }
    }

    override fun onCancelPointerInput() {
        hovered = false
        retarget()
    }

    // A lazy list reuses this node for another item: start that item without a highlight.
    override fun onReset() {
        hovered = false
        fade?.cancel()
        alpha.floatValue = 0f
    }

    private fun retarget() {
        val target = if (hovered && enabled) 1f else 0f
        fade?.cancel()
        if (!isAttached || !currentValueOf(LocalUiPrefs).animates(AnimationKind.Hover)) {
            alpha.floatValue = target
            return
        }
        val ms = if (target == 0f) HOVER_OUT_MS else HOVER_IN_MS
        fade = coroutineScope.launch {
            animate(alpha.floatValue, target, animationSpec = tween(ms, easing = LinearOutSlowInEasing)) { value, _ ->
                alpha.floatValue = value
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val a = alpha.floatValue
        if (a > 0f) {
            if (outline == null || outlineSize != size || outlineDirection != layoutDirection) {
                outline = shape.createOutline(size, layoutDirection, this)
                outlineSize = size
                outlineDirection = layoutDirection
            }
            drawOutline(outline!!, color, alpha = a)
        }
        drawContent()
    }
}

/**
 * Shows [progress] (0–1) of this element's width ([vertical] = false) or height, clipped and faded in step, so a new
 * tab widens into place and an expanded folder's rows grow into the tree, pushing what follows along smoothly.
 * [progress] is read only in the layout and draw phases, so animating it never recomposes.
 */
fun Modifier.revealFraction(progress: () -> Float, vertical: Boolean, fade: () -> Float = progress): Modifier = this
    .graphicsLayer {
        alpha = fade().coerceIn(0f, 1f)
        clip = progress() < 1f || fade() < 1f
        // Fade each draw call on its own. The default gives every fading row an offscreen layer, which costs a lot when
        // a folder with many (hidden) subfolders reveals dozens of rows at once.
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val p = progress().coerceIn(0f, 1f)
        val width = if (vertical) placeable.width else (placeable.width * p).roundToInt()
        val height = if (vertical) (placeable.height * p).roundToInt() else placeable.height
        layout(width, height) { placeable.placeRelative(0, 0) }
    }
