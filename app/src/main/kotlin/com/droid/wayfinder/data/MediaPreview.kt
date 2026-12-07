// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.Drawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.IOException
import java.util.Locale

/** Thrown inside [ImageDecoder.OnHeaderDecodedListener] before frame allocation when canvas dimensions are unsafe. */
internal class AnimatedCanvasTooLargeException(message: String) : IOException(message)

/** Outcome of decoding an animated GIF or WebP via [MediaPreviewLoader.decodeAnimatedResult]. */
sealed interface AnimatedDrawableResult {
    data class Decoded(val drawable: Drawable) : AnimatedDrawableResult
    data object RejectedBounds : AnimatedDrawableResult
    data object Unavailable : AnimatedDrawableResult
}

/** Off-main-thread Android SDK media preview loaders (zero third-party dependencies). */
object MediaPreviewLoader {
    private const val HEADER_PREFIX_BYTES = 512

    fun readHeaderPrefix(file: File, maxBytes: Int = HEADER_PREFIX_BYTES): ByteArray = runCatching {
        if (!FileInfo.isRegularFileNoFollow(file.path)) return@runCatching ByteArray(0)
        file.inputStream().use { inp ->
            val buf = ByteArray(maxBytes.coerceAtLeast(0))
            var total = 0
            while (total < buf.size) {
                val n = inp.read(buf, total, buf.size - total)
                if (n < 0) break
                total += n
            }
            if (total == buf.size) buf else buf.copyOf(total)
        }
    }.getOrDefault(ByteArray(0))

    fun readHeaderPrefix(context: Context, uri: Uri, maxBytes: Int = HEADER_PREFIX_BYTES): ByteArray = runCatching {
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return@runCatching ByteArray(0)
        when (scheme) {
            "file" -> {
                val path = uri.path ?: return@runCatching ByteArray(0)
                readHeaderPrefix(File(path), maxBytes)
            }
            "content" -> {
                context.contentResolver.openInputStream(uri)?.use { inp ->
                    val buf = ByteArray(maxBytes.coerceAtLeast(0))
                    var total = 0
                    while (total < buf.size) {
                        val n = inp.read(buf, total, buf.size - total)
                        if (n < 0) break
                        total += n
                    }
                    if (total == buf.size) buf else buf.copyOf(total)
                } ?: ByteArray(0)
            }
            else -> ByteArray(0)
        }
    }.getOrDefault(ByteArray(0))

    /**
     * Verifies off-main-thread that [uri] resolves to a regular, bounded-length resource within
     * [MediaPreviewSupport.MAX_ANIMATED_FILE_BYTES] before passing it to [ImageDecoder].
     */
    fun isWithinAnimatedSizeLimit(
        context: Context,
        uri: Uri,
        declaredEntrySize: Long = -1L,
    ): Boolean {
        if (declaredEntrySize > MediaPreviewSupport.MAX_ANIMATED_FILE_BYTES) return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        return runCatching {
            when (scheme) {
                "file" -> {
                    val path = uri.path ?: return@runCatching false
                    val actual = FileInfo.regularFileSizeNoFollow(path)
                    MediaPreviewSupport.isAcceptableAnimatedFileSize(actual)
                }
                "content" -> {
                    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                        val declared = afd.length
                        if (declared != AssetFileDescriptor.UNKNOWN_LENGTH) {
                            MediaPreviewSupport.isAcceptableAnimatedFileSize(declared)
                        } else {
                            val st = runCatching { Os.fstat(afd.fileDescriptor) }.getOrNull()
                            if (st != null && st.st_mode != 0) {
                                OsConstants.S_ISREG(st.st_mode) &&
                                    MediaPreviewSupport.isAcceptableAnimatedFileSize(st.st_size)
                            } else {
                                false
                            }
                        }
                    } ?: false
                }
                else -> false
            }
        }.getOrDefault(false)
    }

    /**
     * Extracts embedded album art and basic ID3/MP4/FLAC/Vorbis tags using the official Android SDK
     * [MediaMetadataRetriever] via explicit read-only file descriptors (`file` and `content` schemes
     * only — never passing raw URI strings to Stagefright). Must run on a background IO dispatcher.
     */
    fun extractFallbackAudioMetadata(context: Context, uri: Uri): AudioTrackMetadata {
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return AudioTrackMetadata()
        if (scheme != "file" && scheme != "content") return AudioTrackMetadata()

        val retriever = MediaMetadataRetriever()
        return try {
            when (scheme) {
                "file" -> {
                    val path = uri.path ?: return AudioTrackMetadata()
                    if (!FileInfo.isRegularFileNoFollow(path)) return AudioTrackMetadata()
                    ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        retriever.setDataSource(pfd.fileDescriptor)
                        readRetrieverTagsAndArtwork(retriever)
                    }
                }
                "content" -> {
                    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                        val declaredLen = afd.declaredLength
                        if (declaredLen < 0L) {
                            retriever.setDataSource(afd.fileDescriptor)
                        } else {
                            retriever.setDataSource(afd.fileDescriptor, afd.startOffset, declaredLen)
                        }
                        readRetrieverTagsAndArtwork(retriever)
                    } ?: AudioTrackMetadata()
                }
                else -> AudioTrackMetadata()
            }
        } catch (_: Throwable) {
            AudioTrackMetadata()
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun readRetrieverTagsAndArtwork(retriever: MediaMetadataRetriever): AudioTrackMetadata {
        val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            ?.trim()?.takeIf { it.isNotEmpty() }
        val artist = (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST))
            ?.trim()?.takeIf { it.isNotEmpty() }
        val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            ?.trim()?.takeIf { it.isNotEmpty() }
        val artwork = retriever.embeddedPicture
            ?.takeIf { it.isNotEmpty() && it.size <= MediaPreviewSupport.MAX_ARTWORK_BYTES }
        return AudioTrackMetadata(title = title, artist = artist, album = album, artworkBytes = artwork)
    }

    /** Safely decodes embedded artwork bytes into a downsampled [Bitmap] bounded to [maxEdgePx]. */
    fun decodeArtworkBitmap(bytes: ByteArray?, maxEdgePx: Int = MediaPreviewSupport.MAX_ARTWORK_EDGE_PX): Bitmap? {
        if (bytes == null || bytes.isEmpty() || bytes.size > MediaPreviewSupport.MAX_ARTWORK_BYTES) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (!MediaPreviewSupport.isValidArtworkSourceSize(bounds.outWidth, bounds.outHeight)) {
                return@runCatching null
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = MediaPreviewSupport.computeInSampleSize(bounds.outWidth, bounds.outHeight, maxEdgePx)
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }.getOrNull()
    }

    /**
     * Decodes a GIF or animated WebP using Android's native [ImageDecoder] (API 28+, minSdk 30),
     * rejecting oversized unscaled canvas dimensions *before* Skia allocates full-canvas frame buffers.
     */
    fun decodeAnimatedResult(
        source: ImageDecoder.Source,
        maxEdgePx: Int = MediaPreviewSupport.MAX_ANIMATED_IMAGE_EDGE_PX,
    ): AnimatedDrawableResult = try {
        val drawable = ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
            val srcW = info.size.width
            val srcH = info.size.height
            if (!MediaPreviewSupport.isValidAnimatedCanvasSize(srcW, srcH)) {
                throw AnimatedCanvasTooLargeException(
                    "Animated image canvas exceeds safety bounds: ${srcW}x${srcH}",
                )
            }
            decoder.memorySizePolicy = ImageDecoder.MEMORY_POLICY_LOW_RAM
            val (w, h) = MediaPreviewSupport.computeScaledDimensions(
                srcWidth = srcW,
                srcHeight = srcH,
                maxEdge = maxEdgePx,
            )
            if (w != srcW || h != srcH) {
                decoder.setTargetSize(w, h)
            }
        }
        AnimatedDrawableResult.Decoded(drawable)
    } catch (_: AnimatedCanvasTooLargeException) {
        AnimatedDrawableResult.RejectedBounds
    } catch (_: OutOfMemoryError) {
        AnimatedDrawableResult.RejectedBounds
    } catch (_: Throwable) {
        AnimatedDrawableResult.Unavailable
    }

    /** Convenience wrapper returning the decoded [Drawable] when [decodeAnimatedResult] succeeds. */
    fun decodeAnimatedDrawable(
        source: ImageDecoder.Source,
        maxEdgePx: Int = MediaPreviewSupport.MAX_ANIMATED_IMAGE_EDGE_PX,
    ): Drawable? = (decodeAnimatedResult(source, maxEdgePx) as? AnimatedDrawableResult.Decoded)?.drawable
}
