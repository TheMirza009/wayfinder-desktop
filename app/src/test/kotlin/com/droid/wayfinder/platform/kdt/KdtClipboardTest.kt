// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform.kdt

import com.droid.wayfinder.data.fs.FileUris
import com.droid.wayfinder.platform.FileClipboard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KdtClipboardTest {
    @Test fun prefersGnomeListThenUriList() {
        assertEquals(KdtClipboard.GNOME, KdtClipboard.filesFormat(listOf("text/plain", KdtClipboard.URI_LIST, KdtClipboard.GNOME)))
        assertEquals(KdtClipboard.URI_LIST, KdtClipboard.filesFormat(listOf("text/plain", KdtClipboard.URI_LIST)))
        assertNull(KdtClipboard.filesFormat(listOf("text/plain;charset=utf-8")))
    }

    @Test fun readsWhatItWrites() {
        val paths = listOf("/tmp/a b.txt", "/tmp/c.png")
        assertEquals(FileClipboard.Files(paths, true), KdtClipboard.parseFiles(KdtClipboard.GNOME, FileUris.gnomeCopied(paths, true).toByteArray()))
        assertEquals(FileClipboard.Files(paths, false), KdtClipboard.parseFiles(KdtClipboard.GNOME, FileUris.gnomeCopied(paths, false).toByteArray()))
        assertEquals(FileClipboard.Files(paths, false), KdtClipboard.parseFiles(KdtClipboard.URI_LIST, FileUris.uriList(paths).toByteArray()))
    }

    @Test fun ignoresOtherFormatsAndEmptyLists() {
        assertNull(KdtClipboard.parseFiles("text/plain", "/tmp/a".toByteArray()))
        assertNull(KdtClipboard.parseFiles(KdtClipboard.URI_LIST, ByteArray(0)))
    }

    @Test fun onePictureGoesAlongAsAPicture() {
        assertEquals("image/png", FileClipboard.pictureMime(listOf("/tmp/a.PNG")))
        assertEquals("image/jpeg", FileClipboard.pictureMime(listOf("/tmp/a.jpg")))
        assertNull(FileClipboard.pictureMime(listOf("/tmp/a.png", "/tmp/b.png")))
        assertNull(FileClipboard.pictureMime(listOf("/tmp/a.txt")))
    }
}
