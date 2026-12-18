// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.fs

import java.io.File
import java.util.concurrent.FutureTask
import com.droid.wayfinder.data.browse.FileEntry

/** Lists the first folder while the window is still being created, so the first frame already has it. */
object StartupListing {
    private class Listing(val path: String, val modified: Long, val entries: List<FileEntry>)

    @Volatile private var task: FutureTask<Listing?>? = null

    fun prefetch(path: () -> String) {
        val t = FutureTask {
            val folder = path()
            val modified = File(folder).lastModified()
            if (!FsPath.isLocalFile(folder) || !File(folder).isDirectory) null
            else Listing(folder, modified, LocalFileSystem().list(folder))
        }
        task = t
        Thread(t, "startup-listing").apply { isDaemon = true }.start()
    }

    /** The prefetched entries of [path], once; null if there are none or the folder has changed since. */
    fun take(path: String): List<FileEntry>? {
        val t = task ?: return null
        task = null
        val listing = runCatching { t.get() }.getOrNull() ?: return null
        return listing.entries.takeIf { listing.path == path && File(path).lastModified() == listing.modified }
    }
}
