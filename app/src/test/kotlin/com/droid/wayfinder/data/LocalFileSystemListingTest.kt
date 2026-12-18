// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import com.droid.wayfinder.data.fs.LocalFileSystem

class LocalFileSystemListingTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun listsFilesFoldersAndSymlinks() {
        val dir = tmp.newFolder()
        val file = File(dir, "file.txt").apply { writeText("hello"); setLastModified(1_600_000_000_000L) }
        val sub = File(dir, "sub").apply { mkdir(); setLastModified(1_500_000_000_000L) }
        Files.createSymbolicLink(File(dir, "fileLink").toPath(), file.toPath())
        Files.createSymbolicLink(File(dir, "subLink").toPath(), sub.toPath())

        val entries = LocalFileSystem().list(dir.path).associateBy { it.name }
        assertEquals(setOf("file.txt", "sub", "fileLink", "subLink"), entries.keys)

        fun check(name: String, isDir: Boolean, isLink: Boolean, size: Long) {
            val entry = entries.getValue(name)
            assertEquals("$name isDir", isDir, entry.isDir)
            assertEquals("$name isLink", isLink, entry.isLink)
            assertEquals("$name size", size, entry.size)
        }
        check("file.txt", isDir = false, isLink = false, size = 5L)
        check("sub", isDir = true, isLink = false, size = 0L)
        check("fileLink", isDir = false, isLink = true, size = 5L)
        check("subLink", isDir = true, isLink = true, size = 0L)

        assertEquals(1_600_000_000_000L, entries.getValue("file.txt").modified)
        assertEquals(1_500_000_000_000L, entries.getValue("sub").modified)
        // A link reports its own modification time, not the target's.
        for (name in listOf("fileLink", "subLink")) {
            val own = Files.getLastModifiedTime(File(dir, name).toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)
            assertEquals(own.toMillis(), entries.getValue(name).modified)
        }
        assertFalse(entries.getValue("file.txt").isHidden)
    }

    @Test fun listsTenThousandFilesQuickly() {
        val dir = tmp.newFolder()
        repeat(10_000) { File(dir, "f$it.txt").writeText("x") }
        val start = System.nanoTime()
        val entries = LocalFileSystem().list(dir.path)
        val ms = (System.nanoTime() - start) / 1_000_000
        assertEquals(10_000, entries.size)
        assertTrue("listing took $ms ms", ms < 2_000)   // catches per-file process spawns or extra I/O, not a benchmark
    }
}
