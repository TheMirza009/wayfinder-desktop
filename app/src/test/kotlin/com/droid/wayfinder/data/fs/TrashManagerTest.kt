// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.fs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.file.Files

class TrashManagerTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var root: File
    private lateinit var home: File
    private lateinit var trash: TrashManager

    @Before
    fun setUp() {
        root = tmp.newFolder("Trash")
        home = tmp.newFolder("home")
        File(root, "files").mkdirs()
        File(root, "info").mkdirs()
        trash = TrashManager(root)
    }

    /** Puts an item in the bin the way `gio trash` does; [encodedPath] is the raw `Path=` value. */
    private fun trashed(name: String, encodedPath: String, date: String = "2026-12-07T15:50:44"): File {
        File(root, "info/$name.trashinfo").writeText("[Trash Info]\nPath=$encodedPath\nDeletionDate=$date\n")
        return File(root, "files/$name").apply { writeText(name) }
    }

    @Test
    fun listShowsOnlyItemsWithARecord() {
        val item = trashed("a.txt", "${home.path}/docs/a.txt")
        File(root, "files/orphan.txt").writeText("x")

        val entry = trash.list().single()
        assertEquals(item.path, entry.path)
        assertEquals("${home.path}/docs", entry.subtitle)
        assertTrue(entry.modified > 0L)
        assertTrue(trash.isTopLevelItem(entry.path))
        assertFalse(trash.isNestedItem(entry.path))
    }

    @Test
    fun percentEncodedPathsDecode() {
        val item = trashed("my 100%.txt", "${home.path}/my%20100%25+%C3%A9.txt")
        assertEquals("${home.path}/my 100%+\u00e9.txt", trash.originalOf(item.path))
    }

    @Test
    fun restorePutsTheItemBackAndNeverOverwrites() {
        val target = File(home, "docs/a.txt")
        val first = trashed("a.txt", target.path)
        assertEquals(target.path, trash.restore(first.path))
        assertEquals("a.txt", target.readText())
        assertFalse(File(root, "info/a.txt.trashinfo").exists())

        val second = trashed("a.2.txt", target.path)
        assertEquals(File(home, "docs/a (restored 1).txt").path, trash.restore(second.path))
        assertEquals("a.txt", target.readText())
    }

    @Test
    fun deletePermanentlyRemovesItemAndRecordAndRefusesOutsidePaths() {
        val item = trashed("a.txt", "${home.path}/a.txt")
        val outside = File(home, "keep.txt").apply { writeText("x") }

        assertThrows(IOException::class.java) { trash.deletePermanently(outside.path) }
        assertTrue(outside.exists())

        trash.deletePermanently(item.path)
        assertFalse(item.exists())
        assertFalse(File(root, "info/a.txt.trashinfo").exists())
    }

    @Test
    fun emptyClearsTheBinWithoutFollowingLinks() {
        trashed("a.txt", "${home.path}/a.txt")
        val kept = File(home, "keep.txt").apply { writeText("x") }
        Files.createSymbolicLink(File(root, "files/link").toPath(), home.toPath())

        trash.empty()

        assertEquals(0, File(root, "files").list()!!.size)
        assertEquals(0, File(root, "info").list()!!.size)
        assertTrue(kept.exists())
    }

    @Test
    fun findTrashedNamePicksTheNewestRecord() {
        val original = "${home.path}/a.txt"
        trashed("a.txt", original, "2026-01-01T10:00:00")
        trashed("a.2.txt", original, "2026-02-01T10:00:00")

        assertEquals("a.2.txt", trash.findTrashedName(original))
        assertNull(trash.findTrashedName("${home.path}/missing.txt"))
    }
}
