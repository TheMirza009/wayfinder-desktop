// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.VectorConverter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import com.droid.wayfinder.data.AnimationKind
import com.droid.wayfinder.data.UiPrefs
import kotlin.math.roundToInt

/** Look-and-feel preferences of every window (SharedUi.uiPrefs), provided by Main.kt. Tests get the defaults. */
val LocalUiPrefs = compositionLocalOf { UiPrefs() }

// ── Control Panel ──────────────────────────────────────────────────────────
private const val HOVER_IN_MS = 60
private const val HOVER_OUT_MS = 110

/** Where a highlight fade starts: [target]'s own colour at zero alpha when coming from nothing, so it never passes through black. */
internal fun hoverStart(now: Color, target: Color): Color =
    if (now.alpha == 0f && target.alpha > 0f) target.copy(alpha = 0f) else now

/** Where it ends: the current colour at zero alpha when [target] is transparent. */
internal fun hoverGoal(now: Color, target: Color): Color =
    if (target.alpha == 0f) now.copy(alpha = 0f) else target

/**
 * [target], reached with a short fade that only moves alpha when going to or from transparent, so quick passes of the
 * pointer still show a highlight. Immediate when hover animations are off.
 */
@Composable
fun animatedHoverColor(target: Color): Color {
    if (!LocalUiPrefs.current.animates(AnimationKind.Hover)) return target
    val color = remember { Animatable(target, Color.VectorConverter(target.colorSpace)) }
    LaunchedEffect(target) {
        color.snapTo(hoverStart(color.value, target))
        color.animateTo(hoverGoal(color.value, target), tween(if (target.alpha == 0f) HOVER_OUT_MS else HOVER_IN_MS, easing = LinearOutSlowInEasing))
    }
    return color.value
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
    }
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val p = progress().coerceIn(0f, 1f)
        val width = if (vertical) placeable.width else (placeable.width * p).roundToInt()
        val height = if (vertical) (placeable.height * p).roundToInt() else placeable.height
        layout(width, height) { placeable.placeRelative(0, 0) }
    }
