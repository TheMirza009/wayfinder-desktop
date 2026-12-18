// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.benchmark

import java.io.File
import java.io.FileFilter
import java.io.IOException
import com.droid.wayfinder.data.browse.naturalCompare

/** Rules for Wayfinder's "Save as" dialog: what a typed name means, which folders to list, and the write itself. */
object SaveTarget {
    // ── Control Panel ──────────────────────────────────────────────────────
    /** The longest file name most Linux file systems accept, in bytes. */
    private const val MAX_NAME_BYTES = 255

    /** How a save ended. */
    sealed interface Result {
        data object Saved : Result

        /** A file is there already: ask before replacing it. */
        data object Exists : Result

        data class Failed(val message: String) : Result
    }

    // ── Names ──────────────────────────────────────────────────────────────

    /** Where [typed] points from [folder]: an absolute path, a path relative to [folder], or a plain name in it. */
    fun resolve(folder: File, typed: String): File {
        val text = typed.trim()
        val raw = if (text.startsWith("/")) File(text) else File(folder, text)
        return raw.toPath().normalize().toFile()
    }

    /** Why [typed] can't name a file, or null when it can. Reads nothing from disk, so it can run on every keystroke. */
    fun nameProblem(typed: String): String? {
        val text = typed.trim()
        val leaf = text.substringAfterLast('/')
        return when {
            text.isEmpty() -> "Enter a name"
            '\u0000' in text -> "The name can't contain that character"
            leaf.isEmpty() || leaf == "." || leaf == ".." -> "Enter a file name, not a folder"
            leaf.toByteArray(Charsets.UTF_8).size > MAX_NAME_BYTES -> "The name is too long"
            else -> null
        }
    }

    // ── Disk ───────────────────────────────────────────────────────────────

    /** Why nothing can be written at [target], or null when it can. Reads the disk: call it off the UI thread. */
    fun targetProblem(target: File): String? {
        val parent = target.parentFile
        return when {
            parent == null || !parent.isDirectory -> "That folder doesn't exist"
            target.isDirectory -> "A folder has that name"
            !parent.canWrite() -> "You can't save in this folder"
            else -> null
        }
    }

    /** Writes [bytes] to [target], unless it can't be written, or it exists and [replace] is false. Off the UI thread. */
    fun save(target: File, bytes: ByteArray, replace: Boolean): Result {
        targetProblem(target)?.let { return Result.Failed(it) }
        if (target.exists() && !replace) return Result.Exists
        return try {
            target.writeBytes(bytes)
            Result.Saved
        } catch (e: IOException) {
            Result.Failed("Couldn't save: ${e.message}")
        }
    }

    /** Makes the folder [target] (Q2). Returns why it couldn't, or null when it did. Reads the disk: off the UI thread. */
    fun createFolder(target: File): String? {
        val parent = target.parentFile
        val problem = when {
            parent == null || !parent.isDirectory -> "That folder doesn't exist"
            target.exists() -> "“${target.name}” already exists"
            !parent.canWrite() -> "You can't make a folder here"
            else -> null
        }
        if (problem != null) return problem
        return if (target.mkdir()) null else "Couldn't make “${target.name}”"
    }

    /** The subfolders of [folder] that aren't hidden, in natural name order. Reads the disk: call it off the UI thread. */
    fun subfolders(folder: File): List<File> =
        folder.listFiles(FileFilter { it.isDirectory && !it.name.startsWith(".") }).orEmpty()
            .sortedWith { a, b -> naturalCompare(a.name, b.name) }
}
