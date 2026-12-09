// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Opens a terminal in a folder. Every terminal starts in the working directory of the process that launches it. */
object DesktopTerminal {

    // ── Control Panel ─────────────────────────────────────────────────────────

    /** Tried in order after $TERMINAL and xdg-terminal-exec. */
    private val CANDIDATES = listOf(
        "kitty", "alacritty", "foot", "wezterm", "ghostty", "konsole", "gnome-terminal", "ptyxis", "xfce4-terminal", "tilix", "xterm",
    )

    // Wayfinder's own launch tokens are stale by now and can keep the terminal from getting focus.
    private val STALE_VARIABLES = listOf("XDG_ACTIVATION_TOKEN", "DESKTOP_STARTUP_ID")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The command to run: $TERMINAL, then xdg-terminal-exec, then the first installed candidate; null when none is installed. */
    internal fun command(env: Map<String, String>, onPath: (String) -> Boolean): List<String>? {
        env["TERMINAL"]?.trim()?.split(Regex("\\s+"))?.takeIf { it.first().isNotEmpty() && onPath(it.first()) }?.let { return it }
        if (onPath("xdg-terminal-exec")) return listOf("xdg-terminal-exec")
        return CANDIDATES.firstOrNull(onPath)?.let { listOf(it) }
    }

    private fun onPath(name: String, env: Map<String, String>): Boolean =
        env["PATH"].orEmpty().split(File.pathSeparatorChar).any { it.isNotEmpty() && File(it, name).canExecute() }

    /** Opens a terminal whose working directory is [dir]. [onError] runs on the main thread with a message. */
    fun open(dir: String, onError: (String) -> Unit) {
        scope.launch {
            val env = System.getenv()
            val error = when {
                !File(dir).isDirectory -> "Folder not found"
                else -> {
                    val command = command(env) { onPath(it, env) }
                    if (command == null) "No terminal found. Set the TERMINAL environment variable."
                    else runCatching {
                        ProcessBuilder(command).directory(File(dir)).apply { STALE_VARIABLES.forEach { environment().remove(it) } }
                            .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start()
                        null
                    }.getOrElse { it.message ?: "Couldn't open a terminal" }
                }
            }
            if (error != null) withContext(Dispatchers.Main) { onError(error) }
        }
    }
}
