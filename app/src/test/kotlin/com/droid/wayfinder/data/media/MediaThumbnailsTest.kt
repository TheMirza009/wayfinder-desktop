// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.media

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test

class MediaThumbnailsTest {
    private fun ffmpeg(vararg args: String): Boolean = runCatching {
        ProcessBuilder(listOf("ffmpeg", "-v", "error", "-y") + args).inheritIO().start().waitFor() == 0
    }.getOrDefault(false)

    @Test fun framesFromShortVideosAndCoversFromAudio() = runBlocking {
        val dir = createTempDirectory("thumbs").toFile()
        val video = File(dir, "short 'clip': 1.mp4")
        val cover = File(dir, "cover.png")
        val song = File(dir, "song.mp3")
        val silent = File(dir, "silent.mp3")
        assumeTrue(ffmpeg("-f", "lavfi", "-i", "testsrc=duration=0.4:size=64x64:rate=10", video.path))
        assumeTrue(ffmpeg("-f", "lavfi", "-i", "testsrc=size=64x64", "-frames:v", "1", cover.path))
        assumeTrue(ffmpeg("-f", "lavfi", "-i", "sine=duration=0.2", silent.path))
        assumeTrue(ffmpeg("-i", silent.path, "-i", cover.path, "-map", "0", "-map", "1", "-c:a", "copy", "-disposition:v", "attached_pic", song.path))

        assertNotNull(MediaThumbnails.videoFrame(video, File(dir, "out/video.jpg")))
        assertNotNull(MediaThumbnails.audioCover(song, File(dir, "out/song.jpg")))
        assertNull(MediaThumbnails.audioCover(silent, File(dir, "out/silent.jpg")))
        dir.deleteRecursively()
        Unit
    }
}
