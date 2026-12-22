// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.fs

import java.io.Closeable
import java.nio.file.ClosedWatchServiceException
import java.nio.file.FileSystems
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardWatchEventKinds.ENTRY_CREATE
import java.nio.file.StandardWatchEventKinds.ENTRY_DELETE
import java.nio.file.StandardWatchEventKinds.ENTRY_MODIFY
import java.nio.file.WatchKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** After a reload that took t ms, the folder rests for t × this before the next one. */
private const val REST_FACTOR = 10

/**
 * Reports changes made inside a small set of local folders. Bursts of events are coalesced: [onChange] runs
 * [debounceMs] after the first of them, on [scope]'s dispatcher. Calls for one folder never overlap, and while
 * changes keep coming they are spaced so that [onChange] takes at most about a tenth of the time (BT-053).
 */
class FolderWatcher(
    private val scope: CoroutineScope,
    private val debounceMs: Long,
    private val onChange: suspend (String) -> Unit,
) : Closeable {
    private val service = FileSystems.getDefault().newWatchService()
    private val keys = HashMap<String, WatchKey>()

    /** Folders with a change not reported yet, and folders whose [report] loop runs. Both guarded by [lock]. */
    private val changed = HashSet<String>()
    private val reporting = HashSet<String>()
    private val lock = Any()

    init {
        scope.launch(Dispatchers.IO) {
            try {
                while (true) {
                    val key = service.take()
                    key.pollEvents()
                    val folder = (key.watchable() as Path).toString()
                    key.reset()
                    onEvent(folder)
                }
            } catch (_: ClosedWatchServiceException) {
                // close() was called.
            }
        }
    }

    private fun onEvent(folder: String) {
        val start = synchronized(lock) { changed.add(folder); reporting.add(folder) }
        if (start) scope.launch { report(folder) }
    }

    /** Calls [onChange] for [folder] until no change is left, then ends. */
    private suspend fun report(folder: String) {
        var restMs = debounceMs
        while (true) {
            delay(restMs)
            val more = synchronized(lock) { changed.remove(folder).also { if (!it) reporting.remove(folder) } }
            if (!more) return
            val started = System.nanoTime()
            onChange(folder)
            restMs = maxOf(debounceMs, (System.nanoTime() - started) / 1_000_000 * REST_FACTOR)
        }
    }

    /** Replaces the watched set with [folders]; ones that cannot be watched (missing, unreadable) are skipped. */
    @Synchronized
    fun watch(folders: Set<String>) {
        keys.entries.removeIf { (folder, key) ->
            (folder !in folders || !key.isValid).also { if (it) key.cancel() }
        }
        for (folder in folders - keys.keys) {
            runCatching { Paths.get(folder).register(service, ENTRY_CREATE, ENTRY_DELETE, ENTRY_MODIFY) }
                .onSuccess { keys[folder] = it }
        }
    }

    override fun close() = service.close()
}
