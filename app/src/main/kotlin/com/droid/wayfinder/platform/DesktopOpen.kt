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
        val mime = output("gio", "mime", type)
        // The first line reads "Default application for “type”: id.desktop".
        val default = mime.substringBefore('\n').substringAfterLast(": ").trim()
        return parseGioMime(mime).sortedByDescending { it == default }.mapNotNull { id ->
            val file = dirs.map { File(it, id) }.firstOrNull { it.isFile } ?: return@mapNotNull null
            val lines = file.readLines()
            fun value(key: String) = lines.firstOrNull { it.startsWith("$key=") }?.substringAfter('=')
            AppChoice(value("Name") ?: id.removeSuffix(".desktop"), file.path, value("Icon")?.let(::iconFile), id == default)
        }
    }

    /** The image for a desktop file's `Icon=` value: a path, or a name in the hicolor theme or pixmaps. */
    private fun iconFile(icon: String): File? {
        if (icon.startsWith("/")) return File(icon).takeIf { it.isFile }
        val themes = listOf(File(AppDirs.home, ".local/share/icons/hicolor"), File("/usr/share/icons/hicolor"))
        val inThemes = listOf("128x128", "96x96", "256x256", "64x64", "scalable", "48x48", "512x512").asSequence()
            .flatMap { size -> themes.asSequence().map { File(it, "$size/apps/$icon.${if (size == "scalable") "svg" else "png"}") } }
        val pixmaps = sequenceOf("png", "svg").map { File("/usr/share/pixmaps/$icon.$it") }
        return (inThemes + pixmaps).firstOrNull { it.isFile }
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

data class AppChoice(val name: String, val desktopFile: String, val icon: File? = null, val isDefault: Boolean = false)
