// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.fs

import java.io.File
import java.net.URI

/** The `file://` list formats that file managers put on the clipboard. */
object FileUris {
    /**
     * A command-line argument as a start folder: `file://` URIs and relative paths (`wayfinder .`) become
     * absolute paths; network addresses pass through.
     */
    fun startPath(argument: String): String? = when {
        argument.startsWith("file:") -> parse(argument).firstOrNull()
        "://" in argument -> argument
        else -> File(argument).absoluteFile.normalize().path
    }

    fun uri(path: String): String = File(path).toPath().toUri().toString().removeSuffix("/")

    fun uriList(paths: List<String>): String = paths.joinToString("") { uri(it) + "\r\n" }

    /** `x-special/gnome-copied-files`: "copy" or "cut", then one URI per line. */
    fun gnomeCopied(paths: List<String>, cut: Boolean): String =
        (listOf(if (cut) "cut" else "copy") + paths.map(::uri)).joinToString("\n")

    /** Local paths in a URI list; comments, the gnome verb line and non-file URIs are ignored. */
    fun parse(text: String): List<String> = text.lineSequence()
        .map { it.trim().trimEnd('\u0000') }
        .filter { it.startsWith("file:") }
        .mapNotNull { line -> runCatching { File(URI(line)).path }.getOrNull() }
        .toList()
}
