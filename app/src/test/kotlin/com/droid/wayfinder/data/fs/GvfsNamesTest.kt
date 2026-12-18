// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.fs

import org.junit.Assert.assertEquals
import org.junit.Test

class GvfsNamesTest {
    @Test
    fun smbShareShowsShareAndServer() {
        assertEquals("media on nas", GvfsNames.label("smb-share:server=nas,share=media"))
    }

    @Test
    fun mtpHostUnderscoresBecomeSpaces() {
        assertEquals("Google Pixel 8a 1A2B", GvfsNames.label("mtp:host=Google_Pixel_8a_1A2B"))
    }

    @Test
    fun otherMountsShowHostOrServer() {
        assertEquals("example.org", GvfsNames.label("sftp:host=example.org,user=me"))
        assertEquals("nas", GvfsNames.label("dav:server=nas"))
    }

    @Test
    fun unknownNamesAreKept() {
        assertEquals("something", GvfsNames.label("something"))
        assertEquals("burn:", GvfsNames.label("burn:"))
    }
}
