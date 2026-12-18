// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.recent

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.PosixFilePermission
import java.util.EnumMap
import java.util.Locale
import java.util.PriorityQueue
import kotlinx.coroutines.CancellationException
import com.droid.wayfinder.data.browse.FileEntry
import com.droid.wayfinder.data.browse.SearchCategory
import com.droid.wayfinder.data.fs.FileInfo
import com.droid.wayfinder.data.fs.FsPath

/**
 * Discovers recently modified local files with [scan], a pruned single-syscall NIO breadth-first walk.
 *
 * It excludes `.nomedia` folder trees, hidden paths, root `Android/`, symbolic links, non-regular
 * special files (FIFOs/sockets/devices), private app storage, generated build/dependency directories
 * (`build/`, `node_modules/`, `__pycache__/`, virtualenvs, etc.), and compiler intermediate files.
 */
object RecentFiles {
    private const val MAX_PATH_CHARS = 4096

    internal val EXCLUDED_BUILD_DIRS: Set<String> = setOf(
        "build",
        "node_modules",
        "__pycache__",
        "CMakeFiles",
        "DerivedData",
        "Pods",
    )

    internal val EXCLUDED_ARTIFACT_EXTENSIONS: Set<String> = setOf(
        "class",
        "dex",
        "pyc",
        "pyo",
        "o",
        "obj",
        "d",
        "flat",
        "ap_",
        "idsig",
    )

    internal val FORBIDDEN_SYSTEM_PREFIXES: List<String> = listOf(
        "/data/data",
        "/data/user",
        "/data/user_de",
        "/data/system",
        "/data/misc",
        "/proc",
        "/sys",
        "/dev",
        "/system",
        "/vendor",
        "/apex",
        "/etc",
    )

    private inline fun <T> tryOrNull(block: () -> T): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    internal fun isExcludedBuildDir(name: String, parentDir: File?): Boolean {
        if (name in EXCLUDED_BUILD_DIRS) return true
        if (name == "target" && parentDir != null) {
            val p = tryOrNull { parentDir.toPath() } ?: return false
            if (lstatExists(p.resolve("Cargo.toml")) || lstatExists(p.resolve("pom.xml"))) return true
        }
        return false
    }

    internal fun isExcludedArtifactFile(name: String): Boolean {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot >= name.lastIndex) return false
        val ext = name.substring(dot + 1).lowercase(Locale.ROOT)
        return ext in EXCLUDED_ARTIFACT_EXTENSIONS
    }

    private fun lstatExists(path: Path): Boolean =
        tryOrNull { Files.exists(path, LinkOption.NOFOLLOW_LINKS) } ?: false

    /** True when [path] is an existing regular file and NOT a symbolic link, directory, FIFO, socket, or device node. */
    fun isValidRegularFileNoFollow(path: String): Boolean =
        readRegularFileAttrsNoFollow(path) != null

    private fun readRegularFileAttrsNoFollow(path: String): BasicFileAttributes? =
        tryOrNull {
            val attrs = Files.readAttributes(Paths.get(path), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
            if (attrs.isRegularFile && !attrs.isSymbolicLink) attrs else null
        }

    private fun posixModeNoFollow(path: String, nioPath: Path): Int {
        val osMode = FileInfo.mode(path)
        if (osMode != 0) return osMode
        val perms = tryOrNull { Files.getPosixFilePermissions(nioPath, LinkOption.NOFOLLOW_LINKS) } ?: return 0
        var bits = 0x8000 // S_IFREG
        if (PosixFilePermission.OWNER_READ in perms) bits = bits or 0x100
        if (PosixFilePermission.OWNER_WRITE in perms) bits = bits or 0x080
        if (PosixFilePermission.OWNER_EXECUTE in perms) bits = bits or 0x040
        if (PosixFilePermission.GROUP_READ in perms) bits = bits or 0x020
        if (PosixFilePermission.GROUP_WRITE in perms) bits = bits or 0x010
        if (PosixFilePermission.GROUP_EXECUTE in perms) bits = bits or 0x008
        if (PosixFilePermission.OTHERS_READ in perms) bits = bits or 0x004
        if (PosixFilePermission.OTHERS_WRITE in perms) bits = bits or 0x002
        if (PosixFilePermission.OTHERS_EXECUTE in perms) bits = bits or 0x001
        return bits
    }

    /** O(1) `NOFOLLOW_LINKS` dentry check for `.nomedia` or Python `pyvenv.cfg` markers inside [dir]. */
    private fun hasDirExclusionMarkerFast(dir: File): Boolean {
        val p = tryOrNull { dir.toPath() } ?: return false
        return lstatExists(p.resolve(".nomedia")) ||
            lstatExists(p.resolve(".NOMEDIA")) ||
            lstatExists(p.resolve(".NoMedia")) ||
            lstatExists(p.resolve("pyvenv.cfg"))
    }

    private fun isForbiddenOrPrivate(path: String, privateDirs: List<String>): Boolean {
        if (path == "/") return true
        if (FORBIDDEN_SYSTEM_PREFIXES.any { FsPath.isWithin(it, path) }) return true
        if (privateDirs.any { FsPath.isWithin(it, path) }) return true
        return false
    }

    /** Checks only the root directory itself (never parent OS/temp directories above the mounted root). */
    private fun isRootExcluded(root: File, skip: (File) -> Boolean, privateDirs: List<String> = emptyList()): Boolean {
        val path = root.path
        if (isForbiddenOrPrivate(path, privateDirs)) return true
        val canonical = tryOrNull { root.canonicalPath }
        if (canonical != null && isForbiddenOrPrivate(canonical, privateDirs)) return true
        return skip(root) || hasDirExclusionMarkerFast(root)
    }

    private fun validateLocalRootDir(rawRoot: String, skip: (File) -> Boolean, privateDirs: List<String>): File? {
        if (!FsPath.isLocalFile(rawRoot) || rawRoot.contains('\u0000')) return null
        val norm = File(rawRoot).path.trimEnd('/').ifEmpty { "/" }
        if (norm == "/") return null
        val rf = File(norm)
        val nioPath = tryOrNull { rf.toPath() } ?: return null
        val isRealDir = tryOrNull {
            Files.isDirectory(nioPath, LinkOption.NOFOLLOW_LINKS) && !Files.isSymbolicLink(nioPath)
        } ?: false
        if (!isRealDir) return null
        if (isRootExcluded(rf, skip, privateDirs)) return null
        return rf
    }

    private fun pushBounded(queue: PriorityQueue<FileEntry>, entry: FileEntry, limit: Int) {
        if (limit <= 0) return
        if (queue.size >= limit && entry.modified <= queue.peek()!!.modified) return
        queue.add(entry)
        if (queue.size > limit) queue.poll()
    }

    private fun newCategoryBuckets(): EnumMap<SearchCategory, PriorityQueue<FileEntry>> =
        EnumMap<SearchCategory, PriorityQueue<FileEntry>>(SearchCategory::class.java).apply {
            for (cat in SearchCategory.entries) {
                put(cat, PriorityQueue(compareBy { it.modified }))
            }
        }

    /**
     * Merges [primary] (e.g. previous results) with [secondary] (filesystem [scan] results), deduplicating
     * by path, preferring [secondary] metadata, and keeping up to [limitPerCategory] items per category bucket.
     */
    fun merge(
        primary: List<FileEntry>,
        secondary: List<FileEntry>,
        limitPerCategory: Int = 200,
    ): List<FileEntry> {
        if (limitPerCategory <= 0 || (primary.isEmpty() && secondary.isEmpty())) return emptyList()
        val byPath = LinkedHashMap<String, FileEntry>(primary.size + secondary.size)
        for (e in primary) byPath[e.path] = e
        for (e in secondary) byPath[e.path] = e
        val buckets = newCategoryBuckets()
        for (e in byPath.values) {
            pushBounded(buckets[SearchCategory.bucketOf(e.name)]!!, e, limitPerCategory)
        }
        return buckets.values.asSequence().flatten().sortedByDescending { it.modified }.toList()
    }

    private data class QueuedDir(val dir: File, val depth: Int)

    /**
     * Returns recently modified regular files at or after [since], newest first.
     *
     * Hidden folders, `.nomedia` folders, `Android/` at a root, build/dependency folders (`build/`,
     * `node_modules/`, `__pycache__/`, virtualenvs, etc.), symbolic links, non-regular files, folders
     * nested deeper than [FsPath.MAX_DEPTH], and anything [skip] rejects are not entered; the walk stops
     * after [maxDirs] folders or when [isActive] turns false.
     *
     * When [perCategory] is `false` (default), returns up to [limit] overall files; when `true`, keeps up to
     * [limit] files per [SearchCategory] bucket so high-volume code, photos, or extensionless files never
     * evict other types.
     */
    fun scan(
        roots: List<String>,
        since: Long,
        limit: Int = 200,
        maxDirs: Int = 20_000,
        perCategory: Boolean = false,
        privateDirs: List<String> = emptyList(),
        skip: (File) -> Boolean = { false },
        isActive: () -> Boolean = { true },
    ): List<FileEntry> {
        if (limit <= 0 || maxDirs <= 0 || roots.isEmpty() || !isActive()) return emptyList()
        val globalBest = PriorityQueue<FileEntry>(compareBy { it.modified })
        val categoryBuckets = if (perCategory) newCategoryBuckets() else null
        val queue = ArrayDeque<QueuedDir>()
        val rootSet = HashSet<String>()
        val visitedDirs = HashSet<String>()
        val seenFiles = HashSet<String>()
        for (r in roots) {
            val rf = validateLocalRootDir(r, skip, privateDirs) ?: continue
            if (visitedDirs.add(rf.path)) {
                rootSet.add(rf.path)
                queue.add(QueuedDir(rf, depth = 0))
            }
        }
        var dirs = 0
        while (queue.isNotEmpty() && dirs < maxDirs && isActive()) {
            val (dir, depth) = queue.removeFirst()
            dirs++
            val children = listNonExcludedDirectoryChildren(dir) ?: continue
            val isRootDir = dir.path in rootSet
            for (childPath in children) {
                if (!isActive()) break
                val name = childPath.fileName?.toString() ?: continue
                if (!FsPath.isSafeName(name) || name.startsWith(".")) continue
                val fullPath = childPath.toString()
                if (fullPath.length > MAX_PATH_CHARS || isForbiddenOrPrivate(fullPath, privateDirs)) continue
                val attrs = try {
                    Files.readAttributes(childPath, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                } catch (_: Exception) {
                    continue
                }
                if (attrs.isSymbolicLink) continue
                if (attrs.isDirectory) {
                    if (depth + 1 >= FsPath.MAX_DEPTH) continue
                    if (isRootDir && name.equals("Android", ignoreCase = true)) continue
                    if (isExcludedBuildDir(name, dir)) continue
                    val childFile = childPath.toFile()
                    if (!skip(childFile) && visitedDirs.add(childFile.path)) {
                        queue.add(QueuedDir(childFile, depth + 1))
                    }
                    continue
                }
                if (!attrs.isRegularFile) continue
                if (isExcludedArtifactFile(name)) continue
                val m = attrs.lastModifiedTime().toMillis()
                if (m <= 0L || m < since) continue
                val targetQueue = if (categoryBuckets != null) {
                    categoryBuckets[SearchCategory.bucketOf(name)]!!
                } else {
                    globalBest
                }
                if (targetQueue.size >= limit && m <= targetQueue.peek()!!.modified) continue
                val childFile = File(fullPath)
                if (skip(childFile) || !seenFiles.add(fullPath)) continue
                val canonical = tryOrNull { childFile.canonicalPath }
                if (canonical != null && isForbiddenOrPrivate(canonical, privateDirs)) continue
                targetQueue.add(
                    FileEntry(
                        path = fullPath,
                        name = name,
                        isDir = false,
                        size = attrs.size().coerceAtLeast(0L),
                        modified = m,
                        mode = posixModeNoFollow(fullPath, childPath),
                    ),
                )
                if (targetQueue.size > limit) targetQueue.poll()
            }
        }
        val collected = if (categoryBuckets != null) {
            categoryBuckets.values.asSequence().flatten().toList()
        } else {
            globalBest.toList()
        }
        return collected.sortedByDescending { it.modified }
    }

    /**
     * Reads all child [Path]s of [dir] in a single directory stream pass, returning `null` immediately
     * if [dir] cannot be read or contains a `.nomedia` or `pyvenv.cfg` marker.
     */
    private fun listNonExcludedDirectoryChildren(dir: File): List<Path>? {
        return try {
            Files.newDirectoryStream(dir.toPath()).use { stream ->
                val out = ArrayList<Path>()
                for (p in stream) {
                    val n = p.fileName?.toString() ?: continue
                    if (n.equals(".nomedia", ignoreCase = true) || n == "pyvenv.cfg") {
                        return null
                    }
                    out.add(p)
                }
                out
            }
        } catch (_: Exception) {
            val kids = dir.listFiles() ?: return null
            if (kids.any { it.name.equals(".nomedia", ignoreCase = true) || it.name == "pyvenv.cfg" }) null
            else kids.map { it.toPath() }
        }
    }
}
