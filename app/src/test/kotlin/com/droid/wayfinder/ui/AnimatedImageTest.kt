// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import com.droid.wayfinder.ui.preview.openAnimation

class AnimatedImageTest {
    private fun generate(frames: Int, name: String): File {
        val file = File.createTempFile("anim", name).apply { deleteOnExit() }
        val ok = runCatching {
            ProcessBuilder(
                "ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "testsrc=size=32x32:rate=5",
                "-frames:v", "$frames", file.path,
            ).inheritIO().start().waitFor() == 0
        }.getOrDefault(false)
        assumeTrue(ok)
        return file
    }

    @Test fun skiaReadsEveryFrameAndLeavesStillImagesAlone() {
        assertEquals(3, openAnimation(generate(3, ".gif"))!!.frameCount)
        assertNull(openAnimation(generate(1, ".gif")))
    }
}
