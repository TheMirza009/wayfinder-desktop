// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.media

import com.droid.wayfinder.ui.list.scaled
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Surface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FreedesktopThumbnailsTest {
    private fun image(width: Int, height: Int, format: EncodedImageFormat) =
        Surface.makeRasterN32Premul(width, height).makeImageSnapshot().encodeToData(format)!!.bytes

    @Test
    fun uriIsEncodedAsGlibAndKioDo() {
        assertEquals("file:///home/u/a%20b%23%3F%25.png", FreedesktopThumbnails.uri("/home/u/a b#?%.png"))
        assertEquals("file:///p/(1)+'x'&@=,;!\$*:~.png", FreedesktopThumbnails.uri("/p/(1)+'x'&@=,;!\$*:~.png"))
        assertEquals("file:///%D8%A7.png", FreedesktopThumbnails.uri("/ا.png"))
        // The example from the thumbnail specification.
        assertEquals("c6ee772d9e49320e97ec29a7eb5b1697.png", FreedesktopThumbnails.fileName("file:///home/jens/photos/me.png"))
    }

    @Test
    fun savedThumbnailIsFoundUntilTheFileChanges() {
        val path = "/tmp/wayfinder test/photo ${System.nanoTime()}.jpg"
        FreedesktopThumbnails.save(path, 5_000, 42, 256, image(256, 100, EncodedImageFormat.PNG))
        val found = FreedesktopThumbnails.find(path, 5_999, 42, 128)
        assertNotNull(found)
        assertEquals(FreedesktopThumbnails.uri(path), FreedesktopThumbnails.readText(found!!)["Thumb::URI"])
        assertNull(FreedesktopThumbnails.find(path, 6_000, 42, 128))
        assertNull(FreedesktopThumbnails.find(path, 5_000, 43, 128))
        assertNull(FreedesktopThumbnails.find(path, 5_000, 42, 512))
        val file = File(FreedesktopThumbnails.root, "large/" + FreedesktopThumbnails.fileName(FreedesktopThumbnails.uri(path)))
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file.toPath())))
        // Skia still reads a PNG with the added text chunks.
        assertEquals(256, org.jetbrains.skia.Image.makeFromEncoded(found).width)
        assertTrue(!FreedesktopThumbnails.hasFailed(path, 5_000, 42))
    }

    @Test
    fun scaledKeepsTheAspectRatioAndNeverEnlarges() = runBlocking {
        val shrunk = scaled(image(1000, 500, EncodedImageFormat.JPEG), 256)
        assertEquals(256 to 128, shrunk.width to shrunk.height)
        assertEquals(40, scaled(image(40, 20, EncodedImageFormat.PNG), 256).width)
    }

    @Test
    fun scaledAppliesExifOrientation() = runBlocking {
        val jpeg = image(40, 20, EncodedImageFormat.JPEG)
        // An EXIF block saying "rotate 90 degrees" (orientation 6), inserted after the start-of-image marker.
        val exif = byteArrayOf(
            -1, -31, 0, 34, 'E'.code.toByte(), 'x'.code.toByte(), 'i'.code.toByte(), 'f'.code.toByte(), 0, 0,
            'M'.code.toByte(), 'M'.code.toByte(), 0, 42, 0, 0, 0, 8, 0, 1,
            1, 18, 0, 3, 0, 0, 0, 1, 0, 6, 0, 0, 0, 0, 0, 0,
        )
        val rotated = jpeg.copyOfRange(0, 2) + exif + jpeg.copyOfRange(2, jpeg.size)
        val shrunk = scaled(rotated, 256)
        assertEquals(20 to 40, shrunk.width to shrunk.height)
    }
}
