// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.fs

import com.droid.wayfinder.platform.AppDirs
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.attribute.BasicFileAttributes
import java.time.LocalDateTime
import java.time.ZoneId
import com.droid.wayfinder.data.browse.FileEntry

data class Trashed(val original: String, val trashed: String)

/**
 * The freedesktop.org home trash (Trash specification 1.0): items live in `<root>/files/<name>` and their
 * original location and deletion date in `<root>/info/<name>.trashinfo`. Moving to the trash is done by
 * `gio trash`; browsing, restoring and deleting read the folders directly.
 *
 * Other programs write here too: permanent deletion is confined to `<root>/files`, and nothing here follows
 * symbolic links.
 */
class TrashManager(private val root: File = defaultRoot()) {

    private val filesDir = File(root, "files")
    private val infoDir = File(root, "info")

    private data class TrashInfo(val original: String?, val deletedAt: Long?)

    fun isInTrash(path: String): Boolean {
        if (path == FsPath.TRASH_ROOT) return true
        val outer = FsPath.zipSplit(path)?.first ?: path
        if (outer.split('/').any { it == ".." }) return false
        return FsPath.isWithin(filesDir.path, outer)
    }

    /** True when [trashedPath] is a top-level item `<root>/files/<name>`. */
    fun isTopLevelItem(trashedPath: String): Boolean {
        if (FsPath.isZip(trashedPath)) return false
        val file = File(trashedPath)
        return file.parent == filesDir.path && FsPath.isSafeName(file.name)
    }

    /** True when [trashedPath] lies strictly beneath a top-level trashed item (or inside a trashed archive). */
    fun isNestedItem(trashedPath: String): Boolean {
        if (FsPath.isZip(trashedPath)) return isInTrash(trashedPath)
        if (!isInTrash(trashedPath)) return false
        val segments = segmentsBelowFiles(trashedPath)
        return segments.size >= 2 && segments.all { FsPath.isSafeName(it) }
    }

    /** `(label, targetPath)` breadcrumbs rooted at [FsPath.TRASH_ROOT], or null when [path] is outside the Trash. */
    fun breadcrumbsOf(path: String, trashLabel: String = "Trash"): List<Pair<String, String>>? {
        if (path == FsPath.TRASH_ROOT) return listOf(trashLabel to FsPath.TRASH_ROOT)
        if (!isInTrash(path)) return null
        val out = mutableListOf(trashLabel to FsPath.TRASH_ROOT)
        var cur = FsPath.normalize(filesDir.path)
        for (segment in segmentsBelowFiles(path)) {
            cur = "$cur/$segment"
            out += segment.removeSuffix("!") to cur
        }
        return out
    }

    private fun segmentsBelowFiles(path: String): List<String> =
        FsPath.normalize(path).removePrefix(FsPath.normalize(filesDir.path)).split('/').filter { it.isNotEmpty() }

    /**
     * Moves [paths] to the trash with a single `gio trash` process. Items that gio put in another drive's
     * trash are not returned.
     */
    fun moveToTrash(paths: List<String>): List<Trashed> {
        if (paths.isEmpty()) return emptyList()
        val sources = paths.map { File(it).absoluteFile }
        for (src in sources) {
            if (FsPath.isWithin(root.path, src.path) || FsPath.isWithin(src.path, root.path)) {
                throw IOException("Can't move the Trash into itself")
            }
            if (!src.exists() && !FileInfo.isSymlink(src.path)) throw IOException("${src.name} no longer exists")
        }
        // An argument list, never a shell: file names are passed through untouched.
        val process = ProcessBuilder(listOf("gio", "trash", "--") + sources.map { it.path })
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .start()
        val error = process.errorStream.bufferedReader().use { it.readText() }.trim()
        val exit = process.waitFor()
        if (exit != 0) throw IOException(error.ifEmpty { "gio trash failed (exit code $exit)" })
        val names = newestNamesByOriginal()
        return sources.mapNotNull { src ->
            names[src.path]?.let { Trashed(src.path, File(filesDir, it).path) }
        }
    }

    /** The name in `files/` of the most recently trashed item that came from [original], or null. */
    internal fun findTrashedName(original: String): String? = newestNamesByOriginal()[original]

    private fun newestNamesByOriginal(): Map<String, String> =
        infoDir.listFiles().orEmpty()
            .filter { it.name.endsWith(INFO_SUFFIX) }
            .mapNotNull { file ->
                val name = file.name.removeSuffix(INFO_SUFFIX)
                val info = readInfo(name) ?: return@mapNotNull null
                val original = info.original ?: return@mapNotNull null
                if (!Files.exists(File(filesDir, name).toPath(), LinkOption.NOFOLLOW_LINKS)) return@mapNotNull null
                Triple(original, name, info.deletedAt ?: 0L)
            }
            // Ascending, so the newest record wins in toMap().
            .sortedBy { it.third }
            .associate { it.first to it.second }

    fun list(): List<FileEntry> {
        if (FileInfo.isSymlink(filesDir.path)) return emptyList()
        return filesDir.listFiles().orEmpty().mapNotNull { item ->
            val info = readInfo(item.name) ?: return@mapNotNull null
            val attrs = runCatching {
                Files.readAttributes(item.toPath(), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
            }.getOrNull() ?: return@mapNotNull null
            FileEntry(
                path = item.path, name = item.name, isDir = attrs.isDirectory,
                size = if (attrs.isDirectory) 0 else attrs.size(),
                modified = info.deletedAt ?: attrs.lastModifiedTime().toMillis(),
                isHidden = false, subtitle = info.original?.let { File(it).parent }, isLink = attrs.isSymbolicLink,
            )
        }
    }

    private fun infoFile(name: String) = File(infoDir, name + INFO_SUFFIX)

    /** The record of `files/<name>`, or null when there is none. */
    private fun readInfo(name: String): TrashInfo? {
        val file = infoFile(name)
        if (!file.isFile || FileInfo.isSymlink(file.path) || file.length() > MAX_INFO_BYTES) return null
        val lines = runCatching { file.readLines() }.getOrNull() ?: return null
        fun value(key: String) = lines.firstOrNull { it.startsWith("$key=") }?.substringAfter('=')
        val original = value("Path")?.let(::percentDecode)?.takeIf { path ->
            path.startsWith("/") && '\u0000' !in path && path.split('/').none { it == "." || it == ".." } &&
                !FsPath.isWithin(root.path, path)
        }
        val deletedAt = value("DeletionDate")?.let { date ->
            runCatching { LocalDateTime.parse(date).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrNull()
        }
        return TrashInfo(original, deletedAt)
    }

    // Percent escapes are UTF-8 bytes; unlike URLDecoder, '+' stays a plus sign.
    private fun percentDecode(text: String): String {
        val out = ByteArrayOutputStream()
        val bytes = text.toByteArray(Charsets.UTF_8)
        var i = 0
        while (i < bytes.size) {
            val hex = if (bytes[i] == '%'.code.toByte() && i + 2 < bytes.size) {
                String(bytes, i + 1, 2, Charsets.US_ASCII).toIntOrNull(16)
            } else {
                null
            }
            if (hex != null) {
                out.write(hex)
                i += 3
            } else {
                out.write(bytes[i].toInt())
                i++
            }
        }
        return out.toString(Charsets.UTF_8)
    }

    fun originalOf(trashedPath: String): String? =
        if (isTopLevelItem(trashedPath)) readInfo(File(trashedPath).name)?.original else null

    /** Returns the restored path. */
    fun restore(trashedPath: String): String {
        val src = File(trashedPath)
        if (!isTopLevelItem(trashedPath)) throw IOException("Not an item in the Trash")
        if (FileInfo.isSymlink(src.path)) throw IOException("Refusing to restore symbolic link from Trash")
        var dst = File(originalOf(trashedPath) ?: throw IOException("Unknown original location"))
        val parent = dst.parentFile ?: throw IOException("Invalid original location")
        parent.mkdirs()
        if (dst.exists() || FileInfo.isSymlink(dst.path)) {
            val base = dst.nameWithoutExtension
            val ext = dst.extension.let { if (it.isEmpty()) "" else ".$it" }
            var n = 1
            while (File(parent, "$base (restored $n)$ext").let { it.exists() || FileInfo.isSymlink(it.path) }) n++
            dst = File(parent, "$base (restored $n)$ext")
        }
        try {
            Files.move(src.toPath(), dst.toPath())
        } catch (e: FileAlreadyExistsException) {
            throw IOException("Couldn't restore ${src.name}: ${dst.name} already exists", e)
        } catch (_: IOException) {
            // A folder can't be moved to another drive in one step.
            try {
                FileInfo.copyTree(src, dst)
            } catch (e: Exception) {
                FileInfo.deleteTree(dst)
                throw IOException("Couldn't restore ${src.name}: ${e.message}", e)
            }
            FileInfo.deleteTree(src)
        }
        infoFile(src.name).delete()
        return dst.path
    }

    /** Deletes an item of the bin for good; paths outside the bin or through symlinks are refused. */
    fun deletePermanently(trashedPath: String) {
        if (FsPath.isZip(trashedPath) || trashedPath.split('/').any { it == ".." }) {
            throw IOException("Not an item in the Trash")
        }
        refuseLinkedTrash()
        val target = File(trashedPath)
        val topLevel = isTopLevelItem(trashedPath)
        if (!topLevel) {
            if (!isNestedItem(trashedPath)) throw IOException("Not an item in the Trash")
            // Something inside a trashed folder (browsed into from the Trash view).
            val normFiles = FsPath.normalize(filesDir.path)
            var cur: File? = target.parentFile
            while (cur != null && FsPath.normalize(cur.path) != normFiles) {
                if (FileInfo.isSymlink(cur.path)) throw IOException("Refusing to delete through symbolic link in Trash")
                cur = cur.parentFile
            }
        }
        if (!FileInfo.deleteTree(target)) throw IOException("Couldn't delete ${target.name}")
        if (topLevel) infoFile(target.name).delete()
    }

    fun empty() {
        refuseLinkedTrash()
        // Removes links found in the bin, never what they point to.
        filesDir.listFiles()?.forEach { FileInfo.deleteTree(it) }
        // A record stays while its item could not be deleted.
        infoDir.listFiles()?.forEach { record ->
            val item = File(filesDir, record.name.removeSuffix(INFO_SUFFIX))
            if (!Files.exists(item.toPath(), LinkOption.NOFOLLOW_LINKS)) FileInfo.deleteTree(record)
        }
    }

    private fun refuseLinkedTrash() {
        if (listOf(root, filesDir, infoDir).any { FileInfo.isSymlink(it.path) }) {
            throw IOException("Refusing to delete through symbolic link in Trash")
        }
    }

    companion object {
        private const val INFO_SUFFIX = ".trashinfo"
        private const val MAX_INFO_BYTES = 64 * 1024

        private fun defaultRoot(): File = File(
            System.getenv("XDG_DATA_HOME")?.takeIf { it.startsWith("/") } ?: "${AppDirs.home.path}/.local/share",
            "Trash",
        )
    }
}
