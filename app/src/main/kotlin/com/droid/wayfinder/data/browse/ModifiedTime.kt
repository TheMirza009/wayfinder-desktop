// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.browse

import kotlin.math.abs

/** How a "Modified" time reads in the Details pane: "Just now" for the last minute, as Dolphin does. */
object ModifiedTime {
    // ── Control Panel ──────────────────────────────────────────────────────
    /** A change within this long of now counts as "Just now". Also covers small clock differences with a server. */
    const val JUST_NOW_MS = 60_000L

    const val JUST_NOW_LABEL = "Just now"

    /** [full] formats the time when it is older than a minute; an unknown time ([modifiedMs] ≤ 0) goes to it as well. */
    fun format(modifiedMs: Long, nowMs: Long, full: (Long) -> String): String =
        if (modifiedMs > 0 && abs(nowMs - modifiedMs) < JUST_NOW_MS) JUST_NOW_LABEL else full(modifiedMs)
}
