// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.browse

import org.junit.Test
import org.junit.Assert.assertEquals

class ModifiedTimeTest {
    private val now = 1_000_000_000L
    private val full = { ms: Long -> "full:$ms" }

    @Test
    fun underAMinuteIsJustNow() {
        assertEquals("Just now", ModifiedTime.format(now - 5_000, now, full))
        assertEquals("Just now", ModifiedTime.format(now - 59_999, now, full))
        assertEquals("Just now", ModifiedTime.format(now, now, full))
    }

    @Test
    fun aMinuteOrOlderUsesTheFullFormat() {
        assertEquals("full:${now - 60_000}", ModifiedTime.format(now - 60_000, now, full))
        assertEquals("full:${now - 3_600_000}", ModifiedTime.format(now - 3_600_000, now, full))
    }

    @Test
    fun smallClockSkewIntoTheFutureIsJustNow() {
        assertEquals("Just now", ModifiedTime.format(now + 20_000, now, full))
        assertEquals("full:${now + 600_000}", ModifiedTime.format(now + 600_000, now, full))
    }

    @Test
    fun unknownTimeUsesTheFullFormat() {
        assertEquals("full:0", ModifiedTime.format(0, now, full))
    }
}
