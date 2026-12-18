// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.media

import com.droid.wayfinder.platform.AppDirs
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Video frames and audio cover art, made with `ffmpeg` and cached on disk. */
object MediaThumbnails {
    // ── Control Panel ──
    private const val MAX_PROCESSES = 2
    private const val TIMEOUT_SECONDS = 20L
    private const val WIDTH_PX = 320
    private const val COVER_PX = 640

    private val slots = Semaphore(MAX_PROCESSES)

    /** Cache file for [source]'s frame or cover; changes when the file does. */
    fun cacheFile(path: String, size: Long, modified: Long): File {
        val digest = MessageDigest.getInstance("SHA-1").digest("$path|$size|$modified".toByteArray())
        return File(AppDirs.cache, "thumbs/${digest.joinToString("") { "%02x".format(it) }}.jpg")
    }

    /** A frame of the video [source] in [target]; null when none can be read. */
    suspend fun videoFrame(source: File, target: File, width: Int = WIDTH_PX): File? = cached(target) { part ->
        // Clips shorter than a second have no frame at 1 s, so fall back to the start.
        listOf("1", "0").any { at ->
            ffmpeg(listOf("-ss", at), source, listOf("-frames:v", "1", "-vf", "scale=$width:-1"), part) && part.length() > 0
        }
    }

    /** The cover embedded in the audio file [source]; null when it has none. */
    suspend fun audioCover(source: File, target: File): File? = cached(target) { part ->
        ffmpeg(emptyList(), source, listOf("-an", "-frames:v", "1", "-vf", "scale='min($COVER_PX,iw)':-1"), part)
    }

    private suspend fun cached(target: File, make: (File) -> Boolean): File? {
        if (target.length() > 0) return target
        return slots.withPermit {
            target.parentFile.mkdirs()
            val part = File.createTempFile("thumb", ".jpg", target.parentFile)
            try {
                if (make(part) && part.length() > 0 && part.renameTo(target)) target else null
            } finally {
                part.delete()
            }
        }
    }

    private fun ffmpeg(before: List<String>, source: File, after: List<String>, out: File): Boolean = runCatching {
        val command = listOf("ffmpeg", "-v", "error", "-y", "-protocol_whitelist", "file") + before +
            listOf("-i", "file:${source.absolutePath}") + after + out.absolutePath
        val process = ProcessBuilder(command)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        if (process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) process.exitValue() == 0
        else { process.destroyForcibly(); false }
    }.getOrDefault(false)
}
