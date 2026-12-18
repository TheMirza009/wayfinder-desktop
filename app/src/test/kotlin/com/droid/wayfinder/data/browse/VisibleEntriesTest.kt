// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.browse

import com.droid.wayfinder.ui.browser.TabState
import java.util.concurrent.Executors
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class VisibleEntriesTest {
    /** The comparison as it was before it stopped allocating. */
    private fun naturalCompareReference(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                var ei = i
                while (ei < a.length && a[ei].isDigit()) ei++
                var ej = j
                while (ej < b.length && b[ej].isDigit()) ej++
                val na = a.substring(i, ei).trimStart('0')
                val nb = b.substring(j, ej).trimStart('0')
                if (na.length != nb.length) return na.length.compareTo(nb.length)
                val c = na.compareTo(nb)
                if (c != 0) return c
                i = ei
                j = ej
            } else {
                val c = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (c != 0) return c
                i++
                j++
            }
        }
        return (a.length - i).compareTo(b.length - j)
    }

    private fun entry(name: String, dir: Boolean = false, size: Long = 0, modified: Long = 0, hidden: Boolean = name.startsWith(".")) =
        FileEntry("/t/$name", name, dir, size = size, modified = modified, isHidden = hidden)

    private val alphabet = "ab0019AB. -_٣٤z"

    @Test fun naturalCompareMatchesReference() {
        val random = Random(7)
        fun name() = String(CharArray(random.nextInt(0, 9)) { alphabet[random.nextInt(alphabet.length)] })
        repeat(10_000) {
            val a = name()
            val b = name()
            assertEquals("'$a' vs '$b'", naturalCompareReference(a, b).coerceIn(-1, 1), naturalCompare(a, b).coerceIn(-1, 1))
        }
        assertEquals(0, naturalCompare("", ""))
    }

    @Test fun derivedFieldsAreStable() {
        val e = entry("Photo.JPG")
        assertEquals("JPG", e.extension)
        assertEquals(FileKind.Image, e.kind)
        assertEquals("Image", e.typeLabel)
        assertEquals("XYZ file", entry("a.xyz").typeLabel)
        assertEquals("Folder", entry("d", dir = true).typeLabel)
        assertEquals(entry("a.txt"), entry("a.txt").copy())
    }

    private fun tab(entries: List<FileEntry>, key: SortKey = SortKey.Name, asc: Boolean = true) =
        TabState(id = 1, path = "/t", entries = entries, sortKey = key, sortAsc = asc)

    @Test fun matchesSortEntriesForEverySortKey() {
        val entries = (1..40).map { entry("f${(it * 7) % 13}.${if (it % 3 == 0) "txt" else "png"}", dir = it % 5 == 0, size = (it * 31 % 17).toLong(), modified = (it * 11 % 9).toLong(), hidden = it % 4 == 0) }
        for (key in SortKey.entries) for (asc in listOf(true, false)) for (hidden in listOf(true, false)) {
            val expected = sortEntries(entries.filter { hidden || !it.isHidden }, key, asc)
            assertEquals("$key $asc $hidden", expected, tab(entries, key, asc).visible(hidden))
        }
    }

    @Test fun identicalKeyReturnsSameInstance() {
        val entries = listOf(entry("a"), entry("b"))
        val t = tab(entries)
        assertSame(t.visibleEntries(false), t.copy(selection = setOf("/t/a")).visibleEntries(false))
    }

    @Test fun sortOrHiddenChangeMisses() {
        val entries = listOf(entry("a"), entry("b"), entry(".c"))
        val t = tab(entries)
        assertNotSame(t.visibleEntries(false), t.copy(sortAsc = false).visibleEntries(false))
        assertNotSame(t.visibleEntries(false), t.visibleEntries(true))
        assertEquals(listOf("/t/a", "/t/b"), t.visibleEntries(false).paths)
    }

    @Test fun tagsSortFollowsTheMarksInstance() {
        val entries = listOf(entry("a"), entry("b"))
        val before = TagIndex.marks
        try {
            val t = tab(entries, SortKey.Tags)
            TagIndex.marks = Marks()
            val first = t.visibleEntries(false)
            TagIndex.marks = Marks(starred = setOf("/t/b"))
            assertNotSame(first, t.visibleEntries(false))
            assertTrue(t.visibleEntries(false).paths.isNotEmpty())
        } finally {
            TagIndex.marks = before
        }
    }

    @Test fun selectedEntriesKeepListOrderForSmallAndLargeSelections() {
        val entries = (1..100).map { entry("n%03d".format(it)) }
        val t = tab(entries)
        val small = t.copy(selection = setOf("/t/n050", "/t/n002", "/t/missing"))
        assertEquals(listOf("/t/n002", "/t/n050"), small.selectedEntries(false).map { it.path })
        val large = t.copy(selection = entries.take(60).map { it.path }.toSet())
        assertEquals(entries.take(60), large.selectedEntries(false))
    }

    @Test fun parallelCallsAgree() {
        val entries = (1..500).map { entry("file$it") }
        val pool = Executors.newFixedThreadPool(8)
        try {
            val results = (1..16).map { pool.submit<List<String>> { tab(entries).visibleEntries(false).paths } }.map { it.get() }
            assertTrue(results.all { it == results[0] })
        } finally {
            pool.shutdown()
        }
    }
}
