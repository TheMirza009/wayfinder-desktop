// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.browse

data class Ghosted<T>(val item: T, val ghost: Boolean)

/**
 * Remembers the last list shown. Items that vanish can be kept as ghosts, after the item that preceded them, so an
 * exit animation can play; [remove] or [clear] drops them when it ends.
 */
class GhostTracker<T>(private val key: (T) -> String) {
    private class Ghost<T>(val item: T, val anchorKey: String?)

    private var known: List<T> = emptyList()
    private val ghosts = ArrayList<Ghost<T>>()

    val hasGhosts: Boolean get() = ghosts.isNotEmpty()

    /** [current] woven with ghosts. With [keepGone] false, items that vanished are not kept. */
    fun sync(current: List<T>, keepGone: Boolean): List<Ghosted<T>> {
        val now = current.mapTo(HashSet(), key)
        ghosts.removeAll { key(it.item) in now }
        if (keepGone) {
            var anchor: String? = null
            for (p in known) {
                val k = key(p)
                if (k in now) anchor = k
                else if (ghosts.none { key(it.item) == k }) ghosts += Ghost(p, anchor)
            }
        }
        known = current
        if (ghosts.isEmpty()) return current.map { Ghosted(it, false) }
        val byAnchor = ghosts.groupBy { it.anchorKey }
        val out = ArrayList<Ghosted<T>>()
        byAnchor[null]?.forEach { out += Ghosted(it.item, true) }
        for (c in current) {
            out += Ghosted(c, false)
            byAnchor[key(c)]?.forEach { out += Ghosted(it.item, true) }
        }
        // A ghost whose anchor is itself gone goes last.
        ghosts.filter { it.anchorKey != null && it.anchorKey !in now }.forEach { out += Ghosted(it.item, true) }
        return out
    }

    fun remove(itemKey: String) {
        ghosts.removeAll { key(it.item) == itemKey }
    }

    fun clear() = ghosts.clear()
}
