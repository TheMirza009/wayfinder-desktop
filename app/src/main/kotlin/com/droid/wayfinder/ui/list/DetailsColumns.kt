// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui.list

import com.droid.wayfinder.data.browse.MIN_NAME_COLUMN_WIDTH_DP
import com.droid.wayfinder.data.browse.SortKey
import com.droid.wayfinder.ui.browser.AppState

internal const val ROW_FIXED_OVERHEAD_DP = 82f // 48dp row horizontal padding + 34dp leading icon/gap

/** Returns the visible metadata columns in order that fit within [widthDp] while keeping `Name >= 140.dp`. */
internal fun visibleColumnsForWidthDp(s: AppState, widthDp: Float, fontScale: Float = 1f): List<SortKey> {
    val scale = fontScale.coerceIn(1f, 1.35f)
    val availableForMetadataDp = (widthDp - ROW_FIXED_OVERHEAD_DP - MIN_NAME_COLUMN_WIDTH_DP).coerceAtLeast(0f)
    val out = ArrayList<SortKey>(s.columnOrder.size)
    var usedDp = 0f
    for (col in s.columnOrder) {
        if (col == SortKey.Name || !s.isColumnVisible(col)) continue
        val colWidthDp = s.columnWidth(col) * scale
        if (usedDp + colWidthDp <= availableForMetadataDp + 0.5f) {
            out += col
            usedDp += colWidthDp
        } else {
            break
        }
    }
    return out
}
