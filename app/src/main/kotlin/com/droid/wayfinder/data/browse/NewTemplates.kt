// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.browse

import java.io.File
import java.net.URI
import java.util.Locale

/** What the "Create New" menu can make. */
sealed interface NewItemKind {
    data object Folder : NewItemKind
    data object TextFile : NewItemKind
    data object EmptyFile : NewItemKind
    data object Html : NewItemKind
    /** A copy of [source] (a regular file); [ext] is appended to the name when it is missing. */
    data class Template(val source: String, val ext: String, val label: String) : NewItemKind
    /** A `.desktop` file of Type=Link pointing at a URL (the dialog's second field). */
    data object LinkUrl : NewItemKind
    /** A symbolic link to a file or folder (the dialog's second field). */
    data object LinkPath : NewItemKind
}

/** A file template found in a templates folder. [icon] is the desktop entry's `Icon=` value. */
data class NewTemplate(val name: String, val prompt: String?, val source: String, val ext: String, val icon: String?)

/**
 * Finds the templates the "Create New" menu offers, as Dolphin does: `.desktop` files of Type=Link whose URL names the
 * template file, and plain files in the user's templates folder.
 */
object NewTemplates {

    // ── Control Panel ─────────────────────────────────────────────────────────

    private const val SYSTEM_TEMPLATES = "/usr/share/templates"
    private const val LOCAL_SYSTEM_TEMPLATES = "/usr/local/share/templates"

    /** Templates folders, most specific first. */
    fun folders(home: String, userDirs: String?, env: Map<String, String>): List<File> = buildList {
        xdgTemplatesDir(userDirs, home)?.let { add(File(it)) }
        add(File(env["XDG_DATA_HOME"]?.takeIf { it.isNotBlank() } ?: "$home/.local/share", "templates"))
        val dataDirs = env["XDG_DATA_DIRS"]?.split(':')?.filter { it.isNotBlank() }.orEmpty()
        if (dataDirs.isEmpty()) {
            add(File(LOCAL_SYSTEM_TEMPLATES)); add(File(SYSTEM_TEMPLATES))
        } else {
            dataDirs.forEach { add(File(it, "templates")) }
        }
    }.distinct()

    /** `XDG_TEMPLATES_DIR="$HOME/Templates"` from `user-dirs.dirs`, with `$HOME` expanded. */
    fun xdgTemplatesDir(userDirs: String?, home: String): String? = userDirs.orEmpty().lineSequence()
        .map { it.trim() }.firstOrNull { it.startsWith("XDG_TEMPLATES_DIR=") }
        ?.substringAfter('=')?.trim()?.removeSurrounding("\"")?.replace("\$HOME", home)?.takeIf { it.isNotBlank() }

    /** One template from a `.desktop` file, or null when it is not a usable Type=Link entry. */
    fun parseDesktop(text: String, file: File, locale: Locale = Locale.getDefault()): NewTemplate? {
        val keys = HashMap<String, String>()
        var inEntry = false
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("[")) { inEntry = line == "[Desktop Entry]"; continue }
            if (!inEntry || line.startsWith("#") || '=' !in line) continue
            keys.putIfAbsent(line.substringBefore('=').trim(), line.substringAfter('=').trim())
        }
        if (keys["Type"] != "Link" || keys["Hidden"] == "true" || keys["NoDisplay"] == "true") return null
        val url = keys["URL"]?.takeIf { it.isNotBlank() } ?: return null
        val target = when {
            url.startsWith("file:") -> runCatching { File(URI(url)) }.getOrNull()
            url.startsWith("/") -> File(url)
            else -> File(file.parentFile, url)
        }?.takeIf { it.isFile && it.canRead() } ?: return null
        val name = localized(keys, "Name", locale)?.trim()?.trimEnd('…', '.', ' ')?.takeIf { it.isNotEmpty() } ?: return null
        return NewTemplate(name, localized(keys, "Comment", locale), target.path, target.extension, keys["Icon"])
    }

    private fun localized(keys: Map<String, String>, key: String, locale: Locale): String? =
        keys["$key[${locale.language}_${locale.country}]"] ?: keys["$key[${locale.language}]"] ?: keys[key]

    /** Reads every folder; the first template of a name wins. Blocking: call it off the UI thread. */
    fun scan(folders: List<File>, locale: Locale = Locale.getDefault()): List<NewTemplate> {
        val found = LinkedHashMap<String, NewTemplate>()
        for (dir in folders) {
            val files = dir.listFiles()?.filter { it.isFile && !it.name.startsWith(".") }?.sortedBy { it.name }.orEmpty()
            for (f in files) {
                val t = if (f.extension == "desktop") {
                    runCatching { parseDesktop(f.readText(), f, locale) }.getOrNull()
                } else if (f.canRead()) {
                    NewTemplate(f.nameWithoutExtension, null, f.path, f.extension, null)
                } else {
                    null
                }
                if (t != null) found.putIfAbsent(t.name.lowercase(), t)
            }
        }
        return found.values.sortedBy { it.name.lowercase() }
    }

    /** [name] with `.ext` appended unless it already ends with it (any case). */
    fun nameWithExtension(name: String, ext: String): String =
        if (ext.isEmpty() || name.endsWith(".$ext", ignoreCase = true)) name else "$name.$ext"

    /** `Untitled.odt`-style default for the name dialog. */
    fun defaultName(ext: String): String = if (ext.isEmpty()) "Untitled" else "Untitled.$ext"

    /** Contents of a new `.desktop` link to [url] called [name]. */
    fun linkFileText(name: String, url: String): String = "[Desktop Entry]\nType=Link\nName=$name\nURL=$url\n"

    const val HTML_SKELETON = "<!DOCTYPE html>\n<html>\n<head>\n<meta charset=\"utf-8\">\n<title></title>\n</head>\n<body>\n</body>\n</html>\n"
}
