// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import java.awt.datatransfer.DataFlavor
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class FileClipboardTest {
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
}
