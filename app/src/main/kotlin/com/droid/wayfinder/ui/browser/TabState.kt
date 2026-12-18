// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui.browser

import com.droid.wayfinder.data.browse.FileEntry
import com.droid.wayfinder.data.fs.FsPath
import com.droid.wayfinder.data.browse.RecentsFilter
import com.droid.wayfinder.data.browse.SearchFilter
import com.droid.wayfinder.data.browse.SortKey
import com.droid.wayfinder.data.browse.TagIndex
import com.droid.wayfinder.data.browse.VisibleEntries
import com.droid.wayfinder.data.browse.VisibleEntriesMemo
import com.droid.wayfinder.data.browse.VisibleKey
import com.droid.wayfinder.data.browse.ViewMode
import com.droid.wayfinder.data.browse.sortEntries

data class TabError(val message: String, val authHost: String? = null)

/** Immutable state of one browser tab. All transitions are pure functions so they are unit-testable. */
data class TabState(
    val id: Long,
    val path: String,
    val back: List<String> = emptyList(),
    val forward: List<String> = emptyList(),
    val entries: List<FileEntry> = emptyList(),
    val loading: Boolean = false,
    val error: TabError? = null,
    val selection: Set<String> = emptySet(),
    val anchor: String? = null,
    val focused: String? = null,
    val viewMode: ViewMode = ViewMode.Details,
    val sortKey: SortKey = SortKey.Name,
    val sortAsc: Boolean = true,
    val query: String = "",
    val searchResults: List<FileEntry>? = null,
    val searching: Boolean = false,
    val searchFilter: SearchFilter = SearchFilter(),
    val recentsFilter: RecentsFilter = RecentsFilter(),
    val recentsNowMs: Long = 0L,
) {
    val canGoBack get() = back.isNotEmpty()
    val canGoForward get() = forward.isNotEmpty()

    /** The filtered, sorted listing. The result is remembered, so selection and focus changes don't sort again. */
    fun visibleEntries(showHidden: Boolean, now: Long = recentsNowMs): VisibleEntries {
        val recents = searchResults == null && path == FsPath.RECENTS_ROOT
        val base = searchResults ?: entries
        val effectiveNow = when {
            !recents -> 0L
            now != 0L -> now
            else -> entries.maxOfOrNull { it.modified } ?: 0L
        }
        val key = VisibleKey(
            base, sortKey, sortAsc, showHidden, recentsFilter.takeIf { recents }, effectiveNow,
            TagIndex.marks.takeIf { sortKey == SortKey.Tags },
        )
        VisibleEntriesMemo.get(key)?.let { return it }
        val filtered = if (recents) base.filter { recentsFilter.matches(it, effectiveNow) } else base
        return VisibleEntries(sortEntries(filtered.filter { showHidden || !it.isHidden }, sortKey, sortAsc))
            .also { VisibleEntriesMemo.put(key, it) }
    }

    fun visible(showHidden: Boolean, now: Long = recentsNowMs): List<FileEntry> = visibleEntries(showHidden, now).entries

    fun navigatedTo(newPath: String): TabState =
        if (newPath == path) copy(selection = emptySet(), anchor = null, focused = null, query = "", searchResults = null)
        else copy(
            path = newPath, back = back + path, forward = emptyList(), entries = emptyList(),
            selection = emptySet(), anchor = null, focused = null, query = "", searchResults = null, error = null,
        )

    fun goBack(): TabState =
        if (back.isEmpty()) this
        else copy(
            path = back.last(), back = back.dropLast(1), forward = forward + path, entries = emptyList(),
            selection = emptySet(), anchor = null, focused = null, query = "", searchResults = null, error = null,
        )

    fun goForward(): TabState =
        if (forward.isEmpty()) this
        else copy(
            path = forward.last(), forward = forward.dropLast(1), back = back + path, entries = emptyList(),
            selection = emptySet(), anchor = null, focused = null, query = "", searchResults = null, error = null,
        )

    /** Windows/Finder-style click selection. */
    fun clicked(target: String, ctrl: Boolean, shift: Boolean, showHidden: Boolean): TabState {
        val visible = visibleEntries(showHidden)
        val list = visible.paths
        return when {
            shift && anchor != null && visible.indexOf(anchor) >= 0 -> {
                val a = visible.indexOf(anchor)
                val b = visible.indexOf(target)
                val range = list.subList(minOf(a, b), maxOf(a, b) + 1).toSet()
                copy(selection = if (ctrl) selection + range else range, focused = target)
            }
            ctrl -> copy(
                selection = if (target in selection) selection - target else selection + target,
                anchor = target, focused = target,
            )
            else -> copy(selection = setOf(target), anchor = target, focused = target)
        }
    }

    /** Keyboard navigation: move focus by [delta] items; optionally extend the selection. */
    fun moveFocus(delta: Int, extend: Boolean, keepSelection: Boolean, showHidden: Boolean): TabState {
        val visible = visibleEntries(showHidden)
        val list = visible.paths
        if (list.isEmpty()) return this
        val cur = visible.indexOf(focused)
        val next = (if (cur < 0) (if (delta > 0) 0 else list.lastIndex) else cur + delta).coerceIn(0, list.lastIndex)
        val t = list[next]
        return when {
            extend -> {
                val anc = anchor ?: focused ?: t
                val a = visible.indexOf(anc).coerceAtLeast(0)
                copy(selection = list.subList(minOf(a, next), maxOf(a, next) + 1).toSet(), anchor = anc, focused = t)
            }
            keepSelection -> copy(focused = t)
            else -> copy(selection = setOf(t), anchor = t, focused = t)
        }
    }

    fun selectAll(showHidden: Boolean): TabState {
        val list = visibleEntries(showHidden).paths
        return copy(selection = list.toSet(), anchor = list.firstOrNull(), focused = focused ?: list.firstOrNull())
    }

    fun invertSelection(showHidden: Boolean): TabState {
        val list = visibleEntries(showHidden).paths.toSet()
        return copy(selection = list - selection)
    }

    fun selectedEntries(showHidden: Boolean): List<FileEntry> {
        val visible = visibleEntries(showHidden)
        // A small selection in a big folder: look the paths up instead of scanning every entry.
        if (selection.size * SMALL_SELECTION_RATIO < visible.entries.size) {
            return selection.map { visible.indexOf(it) }.filter { it >= 0 }.sorted().map { visible.entries[it] }
        }
        return visible.entries.filter { it.path in selection }
    }

    private companion object {
        // ── Control Panel ──────────────────────────────────────────────────
        /** A selection this many times smaller than the folder is looked up by path rather than found by scanning. */
        const val SMALL_SELECTION_RATIO = 8
    }
}
