// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import com.droid.wayfinder.data.fs.LocalFileSystem
import java.nio.file.Files
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Surface
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import com.droid.wayfinder.ui.browser.BrowserViewModel
import com.droid.wayfinder.ui.list.EntryThumbnail
import com.droid.wayfinder.ui.list.installImageLoader

class ThumbnailFirstFrameTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun loadedThumbnailStaysInMemoryForTheNextCell() {
        installImageLoader(lowMemory = false)
        val folder = Files.createTempDirectory("wayfinder-thumb").toFile()
        val file = folder.resolve("picture.png")
        file.writeBytes(Surface.makeRasterN32Premul(600, 300).makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes)
        val entry = LocalFileSystem().stat(file.path)!!
        val vm = BrowserViewModel()
        var shown by mutableStateOf(true)
        compose.setContent {
            if (shown) EntryThumbnail(vm, entry, sizePx = 200, iconSize = 24.dp, contentScale = ContentScale.Crop, modifier = Modifier.size(200.dp))
        }
        val key = MemoryCache.Key("thumb|${entry.path}|${entry.size}|${entry.modified}|256")
        val cache = SingletonImageLoader.get(PlatformContext.INSTANCE).memoryCache!!
        compose.waitUntil(10_000) { cache[key] != null }
        shown = false
        compose.waitForIdle()
        shown = true
        compose.waitForIdle()
        assertNotNull(cache[key])
        folder.deleteRecursively()
    }
}
