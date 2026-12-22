// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import java.awt.datatransfer.DataFlavor
import java.io.File
import org.junit.Assert.assertEquals
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Surface
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileClipboardTest {
    @get:Rule val tmp = TemporaryFolder()

    /** A text flavor makes Java also offer the paths as plain text, which receivers then paste as "file:///path". */
    @Test fun offersFilesButNoTextFormats() {
        val flavors = FileClipboard.transferable(listOf("/tmp/a.png")).transferDataFlavors
        assertEquals(2, flavors.size)
        assertFalse(flavors.any { it.isFlavorTextType })
        assertEquals(listOf(File("/tmp/a.png")), FileClipboard.transferable(listOf("/tmp/a.png")).getTransferData(DataFlavor.javaFileListFlavor))
    }

    @Test fun aCopiedPictureAlsoOffersTheImage() {
        val flavors = FileClipboard.picturePreview(listOf("/tmp/a.PNG")).transferDataFlavors
        assertEquals(true, DataFlavor.imageFlavor in flavors)
        assertEquals(false, DataFlavor.imageFlavor in FileClipboard.picturePreview(listOf("/tmp/a.txt")).transferDataFlavors)
        assertEquals(false, DataFlavor.imageFlavor in FileClipboard.picturePreview(listOf("/tmp/a.png", "/tmp/b.png")).transferDataFlavors)
    }

    /** `ImageIO` can't read webp: the picture comes through Skia (BT-038). */
    @Test fun aCopiedWebpIsOfferedAsAPicture() {
        assertEquals("image/webp", FileClipboard.pictureMime(listOf("/tmp/a.WEBP")))
        val file = tmp.newFile("a.webp")
        file.writeBytes(Surface.makeRasterN32Premul(30, 20).makeImageSnapshot().encodeToData(EncodedImageFormat.WEBP)!!.bytes)
        val picture = FileClipboard.picturePreview(listOf(file.path)).getTransferData(DataFlavor.imageFlavor) as java.awt.image.BufferedImage
        assertEquals(30 to 20, picture.width to picture.height)
    }
}
