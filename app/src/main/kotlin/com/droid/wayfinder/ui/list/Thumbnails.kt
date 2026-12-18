// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui.list

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import com.droid.wayfinder.data.browse.FileEntry
import com.droid.wayfinder.data.media.FreedesktopThumbnails
import com.droid.wayfinder.platform.Trace
import java.io.File
import com.droid.wayfinder.ui.browser.BrowserViewModel

/**
 * The local file a thumbnail of [e] can be decoded from: the verified regular file itself for safe local
 * storage, or a cached copy for network and cloud files (SMB/NAS, WebDAV, FTP, SAF). Null while fetching
 * or when unavailable/unsafe.
 */
@Composable
internal fun rememberThumbnailFile(vm: BrowserViewModel, e: FileEntry): File? {
    val file by produceState<File?>(null, e.path, e.modified, e.size, e.isLink, e.mode) {
        value = vm.thumbnailSource(e)
    }
    return file
}

/** Image/video thumbnail for [e] (local or network), falling back to the file-type icon until it decodes. */
@Composable
internal fun EntryThumbnail(
    vm: BrowserViewModel,
    e: FileEntry,
    sizePx: Int,
    iconSize: Dp,
    contentScale: ContentScale,
    modifier: Modifier = Modifier,
) {
    if (!vm.canThumbnail(e)) {
        Box(modifier, contentAlignment = Alignment.Center) { Icon(e.icon(), null, Modifier.size(iconSize), tint = e.tint()) }
        return
    }
    // Thumbnail sizes come in classes, so zooming only decodes again when it crosses one.
    val size = if (sizePx > FreedesktopThumbnails.MAX_SIZE) sizePx else FreedesktopThumbnails.sizeClass(sizePx)
    val key = "thumb|${e.path}|${e.size}|${e.modified}|$size"
    val ctx = LocalPlatformContext.current
    // A thumbnail already in memory is drawn on the first frame, so no icon is shown behind it.
    var loaded by remember(key) { mutableStateOf(SingletonImageLoader.get(ctx).memoryCache?.get(MemoryCache.Key(key)) != null) }
    Box(modifier, contentAlignment = Alignment.Center) {
        if (!loaded) Icon(e.icon(), null, Modifier.size(iconSize), tint = e.tint())
        AsyncImage(
            model = remember(key, vm) {
                ImageRequest.Builder(ctx).data(Thumb(vm, e, size)).size(size).memoryCacheKey(key).build()
            },
            contentDescription = e.name,
            contentScale = contentScale,
            modifier = Modifier.matchParentSize(),
            onSuccess = { loaded = true; Trace.thumbnailLoaded() },
            onError = { loaded = false },
        )
    }
}
