// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density

/**
 * `BoxWithConstraints` for content that only needs a coarse answer about its size: [content] gets what [classify]
 * returns and recomposes when that changes, not on every step of a resize.
 */
@Composable
fun <T> BoxWithSizeClass(
    classify: Density.(Constraints) -> T,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.(T) -> Unit,
) {
    // The last class and the slot made for it: handing SubcomposeLayout the same lambda again doesn't recompose it.
    val last = remember(content) { arrayOfNulls<Pair<T, @Composable () -> Unit>>(1) }
    SubcomposeLayout(modifier) { constraints ->
        val sizeClass = classify(constraints)
        val slot = last[0]?.takeIf { it.first == sizeClass }
            ?: Pair<T, @Composable () -> Unit>(sizeClass, { Box { content(sizeClass) } }).also { last[0] = it }
        val placeable = subcompose(Unit, slot.second).single().measure(constraints)
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
}
