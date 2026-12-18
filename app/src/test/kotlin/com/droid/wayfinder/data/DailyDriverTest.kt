// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.droid.wayfinder.data.fs.FileUris
import com.droid.wayfinder.data.fs.FolderWatcher
import com.droid.wayfinder.data.recent.RecentlyUsedXbel

class DailyDriverTest {
    @Test fun watcherReportsANewFileOnce() {
        val dir = createTempDirectory("watch").toFile()
        val scope = CoroutineScope(Dispatchers.Default)
        val fired = CountDownLatch(1)
        val count = AtomicInteger()
        FolderWatcher(scope, 150L) { count.incrementAndGet(); fired.countDown() }.use { watcher ->
            watcher.watch(setOf(dir.path))
            File(dir, "new.txt").writeText("x")
            assertTrue(fired.await(2, TimeUnit.SECONDS))
            Thread.sleep(400)
            assertEquals(1, count.get())
        }
        scope.cancel()
        dir.deleteRecursively()
    }

    @Test fun fileUrisRoundTripSpecialCharacters() {
        val paths = listOf("/tmp/a b/ü#1.txt", "/tmp/100%.txt")
        assertEquals(paths, FileUris.parse(FileUris.gnomeCopied(paths, cut = true)))
        assertEquals(paths, FileUris.parse(FileUris.uriList(paths)))
        assertEquals(emptyList<String>(), FileUris.parse("# comment\nhttps://example.com/a"))
    }

    @Test fun startArgumentsBecomeAbsolutePaths() {
        assertEquals(File("").absolutePath, FileUris.startPath("."))
        assertEquals("/tmp/a b", FileUris.startPath("file:///tmp/a%20b"))
        assertEquals("smb://host/share", FileUris.startPath("smb://host/share"))
    }

    @Test fun xbelKeepsLocalBookmarks() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?>
            <xbel version="1.0">
              <bookmark href="file:///home/u/a%20b.pdf" modified="2026-01-02T03:04:05.123456Z"/>
              <bookmark href="https://example.com/x" modified="2026-01-02T03:04:05Z"/>
            </xbel>"""
        val bookmarks = RecentlyUsedXbel.parse(xml.byteInputStream())
        assertEquals(listOf("/home/u/a b.pdf"), bookmarks.map { it.path })
        assertEquals(1767323045123L, bookmarks.single().modified)
    }
}
