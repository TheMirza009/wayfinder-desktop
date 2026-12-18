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
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Reports changes made inside a small set of local folders. Bursts of events are coalesced: [onChange]
 * runs once, [debounceMs] after the first of them, on [scope]'s dispatcher.
 */
class FolderWatcher(
    private val scope: CoroutineScope,
    private val debounceMs: Long,
    private val onChange: (String) -> Unit,
) : Closeable {
    private val service = FileSystems.getDefault().newWatchService()
    private val keys = HashMap<String, WatchKey>()
    private val pending = ConcurrentHashMap.newKeySet<String>()

    init {
        scope.launch(Dispatchers.IO) {
            try {
                while (true) {
                    val key = service.take()
                    key.pollEvents()
                    val folder = (key.watchable() as Path).toString()
                    key.reset()
                    if (pending.add(folder)) {
                        scope.launch {
                            delay(debounceMs)
                            pending.remove(folder)
                            onChange(folder)
                        }
                    }
                }
            } catch (_: ClosedWatchServiceException) {
                // close() was called.
            }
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
