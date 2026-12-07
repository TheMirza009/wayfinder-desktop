// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import java.io.File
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
     */
    fun open(target: String, onError: (String) -> Unit) = run(listOf("xdg-open", target), onError)

    /** Opens [path] with the application whose desktop file is [app]. */
    fun openWith(app: AppChoice, path: String, onError: (String) -> Unit) =
        run(listOf("gio", "launch", app.desktopFile, path), onError)

    /** Applications registered for [path]'s type, default first. Blocking. */
    fun appsFor(path: String): List<AppChoice> {
        val type = output("gio", "info", "-a", "standard::content-type", path)
            .substringAfter("standard::content-type: ", "").substringBefore('\n').trim()
        if (type.isEmpty()) return emptyList()
        val dirs = listOf(File(AppDirs.home, ".local/share/applications"), File("/usr/share/applications"))
        return parseGioMime(output("gio", "mime", type)).mapNotNull { id ->
            val file = dirs.map { File(it, id) }.firstOrNull { it.isFile } ?: return@mapNotNull null
            val name = file.useLines { lines -> lines.firstOrNull { it.startsWith("Name=") } }?.removePrefix("Name=")
            AppChoice(name ?: id.removeSuffix(".desktop"), file.path)
        }
    }

    /** Desktop file ids from the indented lines of `gio mime <type>` output. */
    internal fun parseGioMime(output: String): List<String> =
        output.lines().filter { it.firstOrNull()?.isWhitespace() == true }
            .map { it.trim() }.filter { it.endsWith(".desktop") }.distinct()

    private fun output(vararg command: String): String = runCatching {
        val process = ProcessBuilder(*command).apply { environment()["LC_ALL"] = "C.UTF-8" }
            .redirectError(ProcessBuilder.Redirect.DISCARD).start()
        process.inputStream.bufferedReader().readText().also { process.waitFor() }
    }.getOrDefault("")

    private fun run(command: List<String>, onError: (String) -> Unit) {
        scope.launch {
            val error = runCatching {
                // Launched apps inherit the pipe, so output goes nowhere instead of being waited on.
                val process = ProcessBuilder(command).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start()
                if (process.waitFor() != 0) "No application can open this file" else null
            }.getOrElse { it.message ?: "Couldn't open" }
            if (error != null) withContext(Dispatchers.Main) { onError(error) }
        }
    }
}

data class AppChoice(val name: String, val desktopFile: String)
