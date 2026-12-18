// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui.preview

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.droid.wayfinder.data.media.MediaPreviewSupport
import kotlinx.coroutines.delay
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image as SkiaImage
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
import com.droid.wayfinder.data.browse.FileEntry
import com.droid.wayfinder.data.browse.FileKind
import com.droid.wayfinder.data.media.MediaFormatters
import com.droid.wayfinder.data.media.MediaInfo
import com.droid.wayfinder.data.media.MediaInspector
import com.droid.wayfinder.data.media.MediaThumbnails
import com.droid.wayfinder.platform.stringResource
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.droid.wayfinder.ui.browser.BrowserViewModel
import com.droid.wayfinder.ui.browser.LocalFocusCoordinator
import com.droid.wayfinder.ui.browser.QuickLookMediaActions
import com.droid.wayfinder.ui.browser.QuickLookMediaMode
import com.droid.wayfinder.ui.list.tint
import com.droid.wayfinder.ui.browser.focusRing
import com.droid.wayfinder.ui.list.icon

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

/** Animated GIF and WebP, decoded frame by frame with Skia (part of Compose). Space or a click pauses. */
@Composable
internal fun AnimatedImagePreview(e: FileEntry, file: File) {
    val opened by produceState<Result<Codec?>?>(null, file, e.modified) {
        value = withContext(Dispatchers.IO) { runCatching { openAnimation(file) } }
    }
    val result = opened ?: run { CircularProgressIndicator(); return }
    val codec = result.getOrNull()
    if (codec == null) {
        // Oversized or unreadable files are not handed to the still-image decoder either.
        if (result.isFailure) {
            Text(stringResource(R.string.quicklook_cant_render_image), style = MaterialTheme.typography.bodyLarge)
        } else {
            AsyncImage(file, e.name, Modifier.fillMaxSize().padding(8.dp), contentScale = ContentScale.Fit)
        }
        return
    }

    var playing by remember(codec) { mutableStateOf(true) }
    var index by remember(codec) { mutableIntStateOf(0) }
    var frame by remember(codec) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(codec, playing) {
        val bitmap = Bitmap().apply { allocPixels(codec.imageInfo) }
        val durations = codec.framesInfo.map { it.duration }
        while (playing || frame == null) {
            val started = System.nanoTime()
            frame = withContext(Dispatchers.IO) {
                codec.readPixels(bitmap, index)
                SkiaImage.makeFromBitmap(bitmap).toComposeImageBitmap()
            }
            if (!playing) break
            val shownFor = durations[index].takeIf { it > MIN_FRAME_MS } ?: DEFAULT_FRAME_MS
            delay((shownFor - (System.nanoTime() - started) / 1_000_000).coerceAtLeast(1))
            index = (index + 1) % durations.size
        }
    }

    val focusCoord = LocalFocusCoordinator.current
    val actions = remember(codec) {
        QuickLookMediaActions(mode = QuickLookMediaMode.AnimatedImage, togglePlayPause = { playing = !playing })
    }
    DisposableEffect(focusCoord, actions) {
        focusCoord.activeQuickLookMediaActions = actions
        onDispose {
            if (focusCoord.activeQuickLookMediaActions === actions) focusCoord.activeQuickLookMediaActions = null
        }
    }
    val shown = frame ?: run { CircularProgressIndicator(); return }
    Image(
        shown, e.name,
        Modifier.fillMaxSize().padding(8.dp).focusProperties { canFocus = false }
            .clickable(remember { MutableInteractionSource() }, indication = null) { playing = !playing },
        contentScale = ContentScale.Fit,
    )
}

/** Null for a still image; throws when the file or its canvas is too large or cannot be decoded. */
internal fun openAnimation(file: File): Codec? {
    require(file.length() <= MediaPreviewSupport.MAX_ANIMATED_FILE_BYTES) { "Animation file too large" }
    val codec = Codec.makeFromData(Data.makeFromBytes(file.readBytes()))
    require(MediaPreviewSupport.isValidAnimatedCanvasSize(codec.width, codec.height)) { "Animation canvas too large" }
    return codec.takeIf { it.frameCount > 1 }
}

// ── Control Panel ──
/** Browsers treat delays this short as "unspecified" and use [DEFAULT_FRAME_MS]. */
private const val MIN_FRAME_MS = 10
private const val DEFAULT_FRAME_MS = 100
