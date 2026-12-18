// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.media

import com.droid.wayfinder.platform.AppDirs
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.InflaterInputStream

/**
 * The thumbnail cache shared by Linux file managers, including Dolphin
 * (https://specifications.freedesktop.org/thumbnail-spec/).
 */
object FreedesktopThumbnails {
    /** Longest side in pixels of each size class, and its folder. */
    private val CLASSES = listOf(128 to "normal", 256 to "large", 512 to "x-large")
    const val MAX_SIZE = 512
    private val FAILURES = "fail/wayfinder-${System.getProperty("jpackage.app-version") ?: "dev"}"
    private const val MAX_TEXT_BYTES = 64 * 1024
    private const val URI_SAFE = "-._~!$&'()*+,;=:@/"
    private const val HEADER_BYTES = 8 + 25 // PNG signature and the IHDR chunk

    // The cacheDir property keeps tests away from the user's real thumbnails.
    val root: File = System.getProperty("wayfinder.cacheDir")?.let { File(it, "thumbnails") }
        ?: File(System.getenv("XDG_CACHE_HOME")?.takeIf { it.startsWith("/") }?.let(::File) ?: File(AppDirs.home, ".cache"), "thumbnails")

    /** The size class that covers [pixels]. */
    fun sizeClass(pixels: Int): Int = CLASSES.firstOrNull { it.first >= pixels }?.first ?: MAX_SIZE

    /** The `file://` URI of [path], encoded byte for byte as GLib and KIO do: it is the cache key. */
    fun uri(path: String): String = buildString {
        append("file://")
        for (byte in path.toByteArray(Charsets.UTF_8)) {
            val c = (byte.toInt() and 0xff).toChar()
            if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in URI_SAFE) append(c)
            else append('%').append("%02X".format(c.code))
        }
    }

    fun fileName(uri: String): String =
        MessageDigest.getInstance("MD5").digest(uri.toByteArray()).joinToString("") { "%02x".format(it) } + ".png"

    /** The cached PNG of [path] that is at least [size] pixels, if it still matches the file. */
    fun find(path: String, modifiedMs: Long, fileSize: Long, size: Int): ByteArray? {
        val uri = uri(path)
        return CLASSES.filter { it.first >= size }.firstNotNullOfOrNull { (_, folder) ->
            read(File(root, "$folder/${fileName(uri)}"))?.takeIf { matches(it, modifiedMs, fileSize) }
        }
    }

    /** Saves [png], a thumbnail of [path] no larger than [size] pixels. */
    fun save(path: String, modifiedMs: Long, fileSize: Long, size: Int, png: ByteArray) {
        val folder = CLASSES.firstOrNull { it.first == size }?.second ?: return
        write(folder, path, modifiedMs, fileSize, png)
    }

    /** Whether making a thumbnail of this version of [path] already failed. */
    fun hasFailed(path: String, modifiedMs: Long, fileSize: Long): Boolean =
        read(File(root, "$FAILURES/${fileName(uri(path))}"))?.let { matches(it, modifiedMs, fileSize) } == true

    /** Remembers the failure with [png] (any tiny image), so the file isn't retried on every visit. */
    fun saveFailure(path: String, modifiedMs: Long, fileSize: Long, png: ByteArray) =
        write(FAILURES, path, modifiedMs, fileSize, png)

    private fun read(file: File): ByteArray? = runCatching { if (file.isFile) file.readBytes() else null }.getOrNull()

    private fun matches(png: ByteArray, modifiedMs: Long, fileSize: Long): Boolean {
        val text = readText(png)
        return text["Thumb::MTime"] == (modifiedMs / 1000).toString() &&
            text["Thumb::Size"].let { it == null || it == fileSize.toString() }
    }

    private fun write(folder: String, path: String, modifiedMs: Long, fileSize: Long, png: ByteArray) {
        // A read-only or full cache must not stop the thumbnail from showing.
        runCatching {
            val dir = File(root, folder).toPath()
            val private = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))
            Files.createDirectories(dir, private)
            val uri = uri(path)
            // Temporary files are created with mode 0600, as the spec requires.
            val part = Files.createTempFile(dir, "wayfinder", ".png")
            try {
                Files.write(
                    part,
                    withText(
                        png,
                        mapOf(
                            "Thumb::URI" to uri,
                            "Thumb::MTime" to (modifiedMs / 1000).toString(),
                            "Thumb::Size" to fileSize.toString(),
                            "Software" to "Wayfinder",
                        ),
                    ),
                )
                Files.move(part, dir.resolve(fileName(uri)), StandardCopyOption.ATOMIC_MOVE)
            } finally {
                Files.deleteIfExists(part)
            }
        }
    }

    /** The text entries before the image data; Qt (Dolphin) compresses long ones as `zTXt`. */
    fun readText(png: ByteArray): Map<String, String> = buildMap {
        var at = 8
        while (at + 12 <= png.size) {
            val length = (0..3).fold(0) { n, i -> (n shl 8) or (png[at + i].toInt() and 0xff) }
            val type = String(png, at + 4, 4, Charsets.ISO_8859_1)
            if (length < 0 || length > png.size - at - 12 || type == "IDAT") break
            if (type == "tEXt" || type == "zTXt") {
                val chunk = String(png, at + 8, length, Charsets.ISO_8859_1)
                val key = chunk.substringBefore('\u0000')
                if (type == "tEXt") put(key, chunk.substringAfter('\u0000'))
                // Compressed: a method byte, then zlib data.
                else if (length > key.length + 2) inflate(png, at + 8 + key.length + 2, length - key.length - 2)?.let { put(key, it) }
            }
            at += length + 12
        }
    }

    private fun inflate(data: ByteArray, from: Int, length: Int): String? = runCatching {
        // Bounded: any program may write to the cache.
        InflaterInputStream(ByteArrayInputStream(data, from, length)).use { String(it.readNBytes(MAX_TEXT_BYTES), Charsets.ISO_8859_1) }
    }.getOrNull()

    /** [png] with a `tEXt` chunk per entry added after its header. */
    fun withText(png: ByteArray, entries: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream(png.size + 256)
        val data = DataOutputStream(out)
        data.write(png, 0, HEADER_BYTES)
        for ((key, value) in entries) {
            val chunk = "tEXt$key\u0000$value".toByteArray(Charsets.ISO_8859_1)
            data.writeInt(chunk.size - 4)
            data.write(chunk)
            data.writeInt(CRC32().apply { update(chunk) }.value.toInt())
        }
        data.write(png, HEADER_BYTES, png.size - HEADER_BYTES)
        return out.toByteArray()
    }
}
