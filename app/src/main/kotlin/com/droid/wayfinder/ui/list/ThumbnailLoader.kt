// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui.list

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.memory.MemoryCache
import coil3.request.Options
import com.droid.wayfinder.data.browse.FileEntry
import com.droid.wayfinder.data.fs.FileInfo
import com.droid.wayfinder.data.browse.FileKind
import com.droid.wayfinder.data.media.FreedesktopThumbnails
import com.droid.wayfinder.data.fs.FsPath
import com.droid.wayfinder.data.media.MediaThumbnails
import com.droid.wayfinder.platform.AppDirs
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.EncodedImageFormat
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.asCoroutineDispatcher
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import com.droid.wayfinder.ui.browser.BrowserViewModel

/** What a list cell asks Coil for: [entry]'s thumbnail, at most [size] pixels on its longest side. */
internal data class Thumb(val vm: BrowserViewModel, val entry: FileEntry, val size: Int)

// ── Control Panel ──
/** Decoded thumbnails kept in memory (Skia bitmaps, outside the Java heap): about 600 at 256 px. */
private const val MEMORY_CACHE_BYTES = 160L * 1024 * 1024

/** The same in Lower memory mode: about 125 at 256 px, a screen or two of Grid. */
private const val LOW_MEMORY_CACHE_BYTES = 32L * 1024 * 1024
private const val LARGE_IMAGE_PIXELS = 12_000_000L
private const val LARGE_IMAGES_AT_ONCE = 2
private const val LOW_MEMORY_LARGE_IMAGES_AT_ONCE = 1

/** Decode threads: few, so thumbnails made while scrolling leave CPU time for the UI thread. */
private const val DECODE_THREADS = 2

/** Large photos need about 100 MB each while decoding. Set once by [installImageLoader], before any image. */
private var largeDecodes = Semaphore(LARGE_IMAGES_AT_ONCE)

/** Sets up the image loader all windows share; [lowMemory] keeps fewer thumbnails. Call before the first image is shown. */
fun installImageLoader(lowMemory: Boolean) {
    largeDecodes = Semaphore(if (lowMemory) LOW_MEMORY_LARGE_IMAGES_AT_ONCE else LARGE_IMAGES_AT_ONCE)
    // Their own daemon threads, apart from Dispatchers.IO that file operations also use.
    val counter = AtomicInteger()
    val decodePool = Executors.newFixedThreadPool(DECODE_THREADS) { task ->
        Thread(task, "thumb-decode-${counter.incrementAndGet()}").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    SingletonImageLoader.setSafe { context ->
        ImageLoader.Builder(context)
            .memoryCache { MemoryCache.Builder().maxSizeBytes(if (lowMemory) LOW_MEMORY_CACHE_BYTES else MEMORY_CACHE_BYTES).build() }
            // Thumbnails are kept on disk by ThumbFetcher, in the cache shared with other file managers.
            .diskCache(null)
            .fetcherCoroutineContext(decodePool)
            .decoderCoroutineContext(decodePool)
            .components { add(ThumbFetcher.Factory) }
            .build()
    }
}

/** Forgets thumbnails that nothing on screen uses. Shown ones stay: the tiles hold them. */
fun dropCachedThumbnails() {
    SingletonImageLoader.get(PlatformContext.INSTANCE).memoryCache?.trimToSize(0)
}

private class ThumbFetcher(private val thumb: Thumb) : Fetcher {
    object Factory : Fetcher.Factory<Thumb> {
        override fun create(data: Thumb, options: Options, imageLoader: ImageLoader): Fetcher = ThumbFetcher(data)
    }

    override suspend fun fetch(): FetchResult {
        val (vm, e, size) = thumb
        val image = if (isShareable(e.path, size)) shared(e, size) else {
            val source = vm.thumbnailSource(e) ?: throw IOException("No thumbnail for ${e.name}")
            scaled(source.readBytes(), size)
        }
        // Not "sampled": the size class is part of the cache key, so a cached image always fits its request.
        return ImageFetchResult(Bitmap.makeFromImage(image).asImage(), isSampled = false, dataSource = DataSource.DISK)
    }

    // Not Wayfinder's own cache folder: its files are passing ones (the benchmark's pictures), and their thumbnails
    // would stay in the cache other file managers share.
    private fun isShareable(path: String, size: Int) = size <= FreedesktopThumbnails.MAX_SIZE &&
        FsPath.isLocalFile(path) && !path.startsWith(FreedesktopThumbnails.root.path + "/") &&
        !path.startsWith(AppDirs.cache.path + "/")

    /** A local file's thumbnail, read from or added to the shared cache. */
    private suspend fun shared(e: FileEntry, size: Int): Image {
        if (!FileInfo.isRegularFileNoFollow(e.path)) throw IOException("Not a regular file: ${e.name}")
        FreedesktopThumbnails.find(e.path, e.modified, e.size, size)?.let { return Image.makeFromEncoded(it) }
        if (FreedesktopThumbnails.hasFailed(e.path, e.modified, e.size)) throw IOException("No thumbnail for ${e.name}")
        val image = try {
            if (e.kind == FileKind.Video) videoThumbnail(e, size) else scaled(File(e.path).readBytes(), size)
        } catch (failure: Exception) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            // Not for videos: they also fail while ffmpeg is missing or the machine is too busy.
            if (e.kind == FileKind.Image) {
                val blank = Surface.makeRasterN32Premul(1, 1).makeImageSnapshot()
                FreedesktopThumbnails.saveFailure(e.path, e.modified, e.size, png(blank))
            }
            throw failure
        }
        FreedesktopThumbnails.save(e.path, e.modified, e.size, size, png(image))
        return image
    }

    private suspend fun videoThumbnail(e: FileEntry, size: Int): Image {
        val cached = MediaThumbnails.cacheFile(e.path, e.size, e.modified)
        val target = File(cached.parentFile, "$size-${cached.name}")
        val frame = MediaThumbnails.videoFrame(File(e.path), target, width = size) ?: throw IOException("No frame in ${e.name}")
        return try {
            scaled(frame.readBytes(), size)
        } finally {
            frame.delete()
        }
    }

    private fun png(image: Image): ByteArray =
        image.encodeToData(EncodedImageFormat.PNG)?.bytes ?: throw IOException("Couldn't encode a thumbnail")
}

/** Decodes [encoded] upright and shrinks it to at most [size] pixels on its longest side. */
internal suspend fun scaled(encoded: ByteArray, size: Int): Image {
    val info = Codec.makeFromData(Data.makeFromBytes(encoded)).imageInfo
    return if (info.width.toLong() * info.height <= LARGE_IMAGE_PIXELS) shrink(encoded, size)
    else largeDecodes.withPermit { shrink(encoded, size) }
}

private fun shrink(encoded: ByteArray, size: Int): Image {
    val source = Image.makeFromEncoded(encoded)
    val scale = minOf(1f, size.toFloat() / maxOf(source.width, source.height))
    val width = maxOf(1, Math.round(source.width * scale))
    val height = maxOf(1, Math.round(source.height * scale))
    val surface = Surface.makeRasterN32Premul(width, height)
    surface.canvas.drawImageRect(
        source,
        Rect.makeWH(source.width.toFloat(), source.height.toFloat()),
        Rect.makeWH(width.toFloat(), height.toFloat()),
        FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR),
        null,
        true,
    )
    return surface.makeImageSnapshot().also { source.close() }
}
