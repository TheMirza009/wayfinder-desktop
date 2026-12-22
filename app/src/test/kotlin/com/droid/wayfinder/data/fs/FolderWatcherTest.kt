// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.fs

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A folder that keeps changing is still reloaded, one reload at a time with rests in between (BT-053). */
class FolderWatcherTest {
    @get:Rule val tmp = TemporaryFolder()
    private val scope = CoroutineScope(Dispatchers.Default)
    private var watcher: FolderWatcher? = null

    private val reports = AtomicInteger()
    private val running = AtomicInteger()
    private val mostAtOnce = AtomicInteger()

    @After fun tearDown() {
        watcher?.close()
        scope.cancel()
    }

    private fun watch(onChange: suspend () -> Unit) {
        watcher = FolderWatcher(scope, DEBOUNCE_MS) {
            val now = running.incrementAndGet()
            mostAtOnce.updateAndGet { most -> maxOf(most, now) }
            reports.incrementAndGet()
            onChange()
            running.decrementAndGet()
        }.apply { watch(setOf(tmp.root.path)) }
    }

    @Test fun oneNewFileGivesOneReport() = runBlocking {
        watch { }
        tmp.newFile("one")
        delay(SETTLE_MS)
        assertEquals(1, reports.get())
    }

    @Test fun aFolderThatKeepsChangingIsReportedWithRests() = runBlocking {
        watch { delay(RELOAD_MS) }
        val until = System.nanoTime() + 2_500_000_000L
        var made = 0
        while (System.nanoTime() < until) {
            tmp.newFile("file${made++}")
            delay(20)
        }
        delay(RELOAD_MS * 10 + SETTLE_MS)
        assertEquals("reports never overlap", 1, mostAtOnce.get())
        assertTrue("${reports.get()} reports", reports.get() in 2..5)
    }

    @Test fun aChangeDuringAReportIsReportedToo() = runBlocking {
        watch { if (reports.get() == 1) { tmp.newFile("during"); delay(RELOAD_MS) } }
        tmp.newFile("first")
        delay(RELOAD_MS * 10 + SETTLE_MS)
        assertEquals(2, reports.get())
    }

    private companion object {
        const val DEBOUNCE_MS = 100L
        const val RELOAD_MS = 100L
        const val SETTLE_MS = 600L
    }
}
