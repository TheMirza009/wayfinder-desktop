// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.browse

/** A filtered, sorted listing and each path's position in it. Immutable. */
class VisibleEntries(val entries: List<FileEntry>) {
    val paths: List<String> = entries.map { it.path }
    private val positions = HashMap<String, Int>(entries.size * 2).apply { this@VisibleEntries.entries.forEachIndexed { i, e -> put(e.path, i) } }

    fun indexOf(path: String?): Int = if (path == null) -1 else positions[path] ?: -1
}

/** What a [VisibleEntries] was computed from. Lists and marks are compared by identity: they are never mutated. */
class VisibleKey(
    val base: List<FileEntry>,
    val sortKey: SortKey,
    val ascending: Boolean,
    val showHidden: Boolean,
    val recentsFilter: RecentsFilter?,
    val recentsNow: Long,
    val marks: Marks?,
) {
    fun sameAs(other: VisibleKey) = base === other.base && sortKey == other.sortKey && ascending == other.ascending &&
        showHidden == other.showHidden && recentsFilter == other.recentsFilter && recentsNow == other.recentsNow &&
        marks === other.marks
}

/** The last few results, so selection and focus changes don't sort again. Thread-safe. */
object VisibleEntriesMemo {
    // ── Control Panel ──────────────────────────────────────────────────────
    /** Enough for two panes and a few background tabs. */
    private const val SLOTS = 8

    private val slots = ArrayDeque<Pair<VisibleKey, VisibleEntries>>(SLOTS)

    @Synchronized fun get(key: VisibleKey): VisibleEntries? = slots.firstOrNull { it.first.sameAs(key) }?.second

    @Synchronized fun put(key: VisibleKey, value: VisibleEntries) {
        slots.removeAll { it.first.sameAs(key) }
        slots.addFirst(key to value)
        while (slots.size > SLOTS) slots.removeLast()
    }
}
