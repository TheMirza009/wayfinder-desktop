// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.droid.wayfinder.R
import com.droid.wayfinder.data.FileEntry
import com.droid.wayfinder.data.FileKind
import com.droid.wayfinder.data.MediaFormatters
import com.droid.wayfinder.data.MediaInfo
import com.droid.wayfinder.data.MediaInspector
import com.droid.wayfinder.data.MediaThumbnails
import com.droid.wayfinder.platform.stringResource
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A local audio or video file: cover or frame, tags and a summary, played by the default application. */
@Composable
internal fun MediaFilePreview(vm: BrowserViewModel, e: FileEntry) {
    val cs = MaterialTheme.colorScheme
    val art by produceState<File?>(null, e.path, e.modified, e.size) {
        value = withContext(Dispatchers.IO) {
            val target = MediaThumbnails.cacheFile(e.path, e.size, e.modified)
            if (e.kind == FileKind.Video) MediaThumbnails.videoFrame(File(e.path), target)
            else MediaThumbnails.audioCover(File(e.path), target)
        }
    }
    val info by produceState<MediaInfo?>(null, e.path, e.modified, e.size) {
        value = MediaInspector.inspectFile(File(e.path))
    }
    val bodyReq = rememberQuickLookBodyLastRequester()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val cover = art
        if (cover != null) {
            AsyncImage(cover, e.name, Modifier.size(320.dp), contentScale = ContentScale.Fit)
        } else {
            Icon(e.icon(), null, Modifier.size(120.dp), tint = e.tint())
        }
        info?.tags?.title?.let { Text(it, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center) }
        info?.tags?.let { tags -> listOfNotNull(tags.artist, tags.album).joinToString("  ·  ") }
            ?.takeIf { it.isNotEmpty() }
            ?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant) }
        FilledTonalButton(
            { vm.closeQuickLook(); vm.openSelection() },
            Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).focusRequester(bodyReq).focusRing(RoundedCornerShape(20.dp)),
        ) {
            Text(stringResource(R.string.action_open_external_player), maxLines = 1, softWrap = false)
        }
        info?.let { Text(MediaFormatters.formatSummary(it), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant) }
    }
}
