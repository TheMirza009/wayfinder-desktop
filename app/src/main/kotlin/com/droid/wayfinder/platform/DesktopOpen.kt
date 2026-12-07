// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Opens files and URLs with the desktop's default application (xdg-open). */
object DesktopOpen {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Opens [target] (a local path or URL) off the UI thread. [onError] runs on the main thread with a message.
     * [chooser] is accepted for "Open with"; until Phase 7 it opens with the default application.
     */
    fun open(target: String, chooser: Boolean, onError: (String) -> Unit) {
        scope.launch {
            val error = runCatching {
                val process = ProcessBuilder("xdg-open", target).redirectErrorStream(true).start()
                val output = process.inputStream.bufferedReader().readText()
                if (process.waitFor() != 0) output.trim().ifEmpty { "No application can open this file" } else null
            }.getOrElse { it.message ?: "Couldn't open" }
            if (error != null) withContext(Dispatchers.Main) { onError(error) }
        }
    }
}
