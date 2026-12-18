// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.browse

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class GhostTrackerTest {
    private fun tracker() = GhostTracker<String> { it }
    private fun List<Ghosted<String>>.show() = joinToString(",") { if (it.ghost) "(" + it.item + ")" else it.item }

    @Test fun nothingRemoved() {
        val t = tracker()
        t.sync(listOf("a", "b"), true)
        assertEquals("a,b", t.sync(listOf("a", "b"), true).show())
    }

    @Test fun middleHeadTailRemoved() {
        val t = tracker()
        t.sync(listOf("a", "b", "c", "d"), true)
        assertEquals("a,(b),c,d", t.sync(listOf("a", "c", "d"), true).show())
        t.clear()
        assertEquals("a,c,d", t.sync(listOf("a", "c", "d"), true).show())
        val h = tracker(); h.sync(listOf("a", "b"), true)
        assertEquals("(a),b", h.sync(listOf("b"), true).show())
        val e = tracker(); e.sync(listOf("a", "b"), true)
        assertEquals("a,(b)", e.sync(listOf("a"), true).show())
    }

    @Test fun adjacentRemovalsKeepOrder() {
        val t = tracker(); t.sync(listOf("a", "b", "c", "d"), true)
        assertEquals("a,(b),(c),d", t.sync(listOf("a", "d"), true).show())
    }

    @Test fun everythingGone() {
        val t = tracker(); t.sync(listOf("a", "b"), true)
        assertEquals("(a),(b)", t.sync(emptyList(), true).show())
    }

    @Test fun notKeptWhenDisabled() {
        val t = tracker(); t.sync(listOf("a", "b"), false)
        assertEquals("a", t.sync(listOf("a"), false).show())
        assertFalse(t.hasGhosts)
    }

    @Test fun ghostComesBackAndRemove() {
        val t = tracker(); t.sync(listOf("a", "b"), true)
        t.sync(listOf("a"), true)
        assertTrue(t.hasGhosts)
        assertEquals("a,b", t.sync(listOf("a", "b"), true).show())
        t.sync(listOf("a"), true); t.remove("b")
        assertEquals("a", t.sync(listOf("a"), true).show())
    }
}
