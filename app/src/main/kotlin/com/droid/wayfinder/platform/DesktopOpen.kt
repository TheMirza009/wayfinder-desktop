// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Opens files and URLs with the desktop's default application (`gio open`). */
object DesktopOpen {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Wayfinder's own launch tokens are stale by now and can keep the viewer from getting focus.
    private val STALE_VARIABLES = listOf("XDG_ACTIVATION_TOKEN", "DESKTOP_STARTUP_ID")

    /**
     * Opens [target] (a local path or URL) off the UI thread. [onError] runs on the main thread with a message.
     */
    fun open(target: String, onError: (String) -> Unit) =
        // xdg-open only stands in for a missing gio: after a failure it may open a browser instead.
        run(listOf("gio", "open", target), onError, ifMissing = listOf("xdg-open", target))

    /** Opens [path] with the application whose desktop file is [app]. */
    fun openWith(app: AppChoice, path: String, onError: (String) -> Unit) =
        run(listOf("gio", "launch", app.desktopFile, path), onError)

    /** [path]'s type and the applications registered for it, default first. Blocking. */
    fun appsFor(path: String, env: Map<String, String> = System.getenv()): AppsForType {
        val type = output(env, "gio", "info", "-a", "standard::content-type", path)
            .substringAfter("standard::content-type: ", "").substringBefore('\n').trim()
        if (type.isEmpty()) return AppsForType()
        val mime = output(env, "gio", "mime", type)
        val dataDirs = dataDirs(env)
        val index = desktopIndex(applicationDirs(env))
        val default = parseDefault(mime)
        val apps = apps(parseGioMime(mime), default, index)
        val all = apps(index.keys.toList(), default = null, index).map { it.copy(isDefault = it.id == default) }
            .sortedBy { it.name.lowercase() }
        val language = env["LANG"].orEmpty().substringBefore('.').substringBefore('@')
        return AppsForType(type, typeDescription(type, dataDirs, language), apps, all)
    }

    /** The launchable entries among [ids], with [default] first. */
    internal fun apps(ids: List<String>, default: String?, index: Map<String, File>): List<AppChoice> =
        ids.sortedByDescending { it == default }.mapNotNull { id ->
            // Wayfinder itself is never offered: it must not become a default by accident.
            val file = index[id]?.takeIf { id != WAYFINDER_ID } ?: return@mapNotNull null
            val lines = runCatching { file.readLines() }.getOrNull() ?: return@mapNotNull null
            // Only the main group: action groups have Name= lines of their own.
            val entry = lines.dropWhile { it.trim() != "[Desktop Entry]" }.drop(1).takeWhile { !it.startsWith("[") }
            fun value(key: String) = entry.firstOrNull { it.startsWith("$key=") }?.substringAfter('=')
            if ((value("Type") ?: "Application") != "Application" || value("Hidden") == "true" || (value("NoDisplay") == "true" && id != default)) return@mapNotNull null
            AppChoice(id, value("Name") ?: id.removeSuffix(".desktop"), file.path, value("Icon")?.let(::iconFile), id == default)
        }

    private fun dataDirs(env: Map<String, String>): List<File> {
        val home = env["XDG_DATA_HOME"]?.ifEmpty { null } ?: File(AppDirs.home, ".local/share").path
        val system = env["XDG_DATA_DIRS"]?.ifEmpty { null } ?: "/usr/local/share:/usr/share"
        return (listOf(home) + system.split(':')).filter { it.isNotEmpty() }.map { File(it) }.distinct()
    }

    internal fun applicationDirs(env: Map<String, String>): List<File> = dataDirs(env).map { File(it, "applications") }

    /** Desktop files by id (`kde/foo.desktop` is `kde-foo.desktop`); the first folder with an id wins. */
    internal fun desktopIndex(dirs: List<File>): Map<String, File> {
        val index = LinkedHashMap<String, File>()
        for (dir in dirs) {
            dir.walkTopDown().maxDepth(3).filter { it.name.endsWith(".desktop") && it.isFile }.forEach {
                index.putIfAbsent(it.relativeTo(dir).path.replace('/', '-'), it)
            }
        }
        return index
    }

    /** shared-mime-info's readable name for [type] ("PNG image"), or [type] itself. */
    internal fun typeDescription(type: String, dataDirs: List<File>, language: String): String {
        val xml = dataDirs.map { File(it, "mime/$type.xml") }.firstOrNull { it.isFile }?.readText() ?: return type
        fun comment(attribute: String) = Regex("<comment$attribute>([^<]*)</comment>").find(xml)?.groupValues?.get(1)
        // Regional names first (pt_BR), then the language (pt), then English.
        val found = listOf(language, language.substringBefore('_'))
            .firstNotNullOfOrNull { comment(" xml:lang=\"${Regex.escape(it)}\"") } ?: comment("") ?: return type
        return found.replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
    }

    /** The default's id from the first line of `gio mime <type>`, or null when there is none. */
    internal fun parseDefault(output: String): String? = output.substringBefore('\n')
        .takeIf { it.startsWith("Default application") }?.substringAfterLast(": ")?.trim()?.ifEmpty { null }

    /** The image for a desktop file's `Icon=` value: a path, or a name in the hicolor theme or pixmaps. */
    internal fun iconFile(icon: String): File? {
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

    /** The standard output of [command] run with [env]; empty when it can't run. Blocking. */
    internal fun output(env: Map<String, String>, vararg command: String): String = runCatching {
        val process = ProcessBuilder(*command).apply {
            environment().clear()
            environment().putAll(env)
            environment().remove("LANGUAGE")
            environment()["LC_ALL"] = "C.UTF-8"
        }.redirectError(ProcessBuilder.Redirect.DISCARD).start()
        process.inputStream.bufferedReader().readText().also { process.waitFor() }
    }.getOrDefault("")

    private fun start(command: List<String>): Process =
        // Launched apps inherit the pipe, so output goes nowhere instead of being waited on.
        ProcessBuilder(command).apply { STALE_VARIABLES.forEach { environment().remove(it) } }
            .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start()

    private fun run(command: List<String>, onError: (String) -> Unit, ifMissing: List<String>? = null) {
        scope.launch {
            val error = runCatching {
                val process = try {
                    start(command)
                } catch (e: IOException) {
                    start(ifMissing ?: throw e)
                }
                Trace.count("open process started")
                if (process.waitFor() != 0) "No application can open this file" else null
            }.getOrElse { it.message ?: "Couldn't open" }
            if (error != null) withContext(Dispatchers.Main) { onError(error) }
        }
    }
}

internal const val WAYFINDER_ID = "wayfinder.desktop"

data class AppChoice(
    val id: String,
    val name: String,
    val desktopFile: String,
    val icon: File? = null,
    val isDefault: Boolean = false,
)

data class AppsForType(
    val type: String = "",
    val description: String = "",
    val apps: List<AppChoice> = emptyList(),
    /** Every application a menu would show, by name, whether or not it claims the type. */
    val all: List<AppChoice> = emptyList(),
)
