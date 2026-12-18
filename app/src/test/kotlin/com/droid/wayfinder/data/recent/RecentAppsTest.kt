// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.recent

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentAppsTest {
    @Test fun roundTrip() {
        val map = mapOf("image/png" to listOf("a.desktop", "b.desktop"), "inode/directory" to listOf("c.desktop"))
        assertEquals(map, RecentApps.parse(RecentApps.serialize(map)))
    }

    @Test fun garbageAndEmptyInput() {
        assertEquals(emptyMap<String, List<String>>(), RecentApps.parse(null))
        assertEquals(emptyMap<String, List<String>>(), RecentApps.parse("nonsense\n\t\nx\t"))
    }

    @Test fun pushMovesToFrontWithoutDuplicates() {
        val map = RecentApps.push(mapOf("t" to listOf("a", "b", "c")), "t", "c")
        assertEquals(listOf("c", "a", "b"), map["t"])
    }

    @Test fun pushCapsTheList() {
        var map = emptyMap<String, List<String>>()
        (1..9).forEach { map = RecentApps.push(map, "t", "app$it") }
        assertEquals(RecentApps.RECENT_APPS_MAX, map["t"]!!.size)
        assertEquals("app9", map["t"]!!.first())
    }

    @Test fun typesAreIsolated() {
        val map = RecentApps.push(RecentApps.push(emptyMap(), "x", "a"), "y", "b")
        assertEquals(listOf("a"), map["x"])
        assertEquals(listOf("b"), map["y"])
    }
}
