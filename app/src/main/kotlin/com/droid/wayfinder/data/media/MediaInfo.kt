// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.media

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt
import com.droid.wayfinder.data.fs.BoundedInputStream

/** Technical media metadata extracted without playing the file. */
data class MediaInfo(
    val container: String? = null,
    val durationUs: Long? = null,
    val overallBitrateBps: Long? = null,
    val videoTracks: List<VideoTrackInfo> = emptyList(),
    val audioTracks: List<AudioTrackInfo> = emptyList(),
    val subtitleTracks: List<SubtitleTrackInfo> = emptyList(),
    val tags: MediaTags? = null,
) {
    val isEmpty: Boolean
        get() = container == null &&
            durationUs == null &&
            overallBitrateBps == null &&
            videoTracks.isEmpty() &&
            audioTracks.isEmpty() &&
            subtitleTracks.isEmpty() &&
            tags == null
}

data class VideoTrackInfo(
    val codec: String,
    val codecProfile: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val rotationDegrees: Int = 0,
    val pixelAspectRatio: Float = 1f,
    val frameRate: Float? = null,
    val bitrateBps: Long? = null,
    val bitDepth: Int? = null,
    val colorSpace: String? = null,
    val colorTransfer: String? = null,
    val colorRange: String? = null,
    val language: String? = null,
    val label: String? = null,
)

data class AudioTrackInfo(
    val codec: String,
    val codecProfile: String? = null,
    val channelCount: Int? = null,
    val sampleRateHz: Int? = null,
    val bitDepth: Int? = null,
    val bitrateBps: Long? = null,
    val language: String? = null,
    val label: String? = null,
)

data class SubtitleTrackInfo(
    val codec: String,
    val language: String? = null,
    val label: String? = null,
)

data class MediaTags(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val year: String? = null,
    val genre: String? = null,
    val encoder: String? = null,
) {
    val isEmpty: Boolean
        get() = title == null && artist == null && album == null && year == null && genre == null && encoder == null
}

/**
 * Inspects audio/video files with the `ffprobe` command, without decoding or playing the media.
 */
object MediaInspector {
    // ── Control Panel ──
    private const val INSPECT_TIMEOUT_MS = 10_000L
    internal const val REMOTE_INSPECT_MAX_BYTES = 8L * 1024L * 1024L

    /** ISO 639-2 codes (as ffprobe reports them) to the two-letter codes [Locale] can display. */
    private val ISO3_LANGUAGES: Map<String, String> by lazy {
        Locale.getISOLanguages().associateBy { Locale.forLanguageTag(it).isO3Language } +
            // Bibliographic variants that differ from the terminology codes above.
            mapOf(
                "alb" to "sq", "arm" to "hy", "baq" to "eu", "bur" to "my", "chi" to "zh", "cze" to "cs",
                "dut" to "nl", "fre" to "fr", "geo" to "ka", "ger" to "de", "gre" to "el", "ice" to "is",
                "mac" to "mk", "mao" to "mi", "may" to "ms", "per" to "fa", "rum" to "ro", "slo" to "sk",
                "tib" to "bo", "wel" to "cy",
            )
    }

    /** Runs ffprobe on a local [file]; null when ffprobe is missing, fails, or finds nothing. */
    suspend fun inspectFile(file: File): MediaInfo? = withContext(Dispatchers.IO) {
        withTimeoutOrNull(INSPECT_TIMEOUT_MS) {
            runCatching { runFfprobe(file.path, input = null, extension = file.extension) }.getOrNull()
        }
    }

    /** Pipes up to [maxBytes] of [openInput] into ffprobe (`-i pipe:0`), for remote and archive entries. */
    suspend fun inspectStream(
        fileName: String,
        fileSizeBytes: Long,
        openInput: () -> InputStream,
        maxBytes: Long = REMOTE_INSPECT_MAX_BYTES,
    ): MediaInfo? = withContext(Dispatchers.IO) {
        withTimeoutOrNull(INSPECT_TIMEOUT_MS) {
            runCatching {
                val extension = fileName.substringAfterLast('.', "")
                val info = openInput().use { runFfprobe("pipe:0", BoundedInputStream(it, maxBytes), extension) }
                // A piped prefix has no total size, so ffprobe often cannot report the bitrate itself.
                info?.copy(
                    overallBitrateBps = info.overallBitrateBps ?: computeOverallBitrate(
                        fileSizeBytes = fileSizeBytes,
                        durationUs = info.durationUs,
                        trackBitrates = info.videoTracks.mapNotNull { it.bitrateBps } +
                            info.audioTracks.mapNotNull { it.bitrateBps },
                    ),
                )
            }.getOrNull()
        }
    }

    private fun runFfprobe(target: String, input: InputStream?, extension: String): MediaInfo? {
        val process = ProcessBuilder(
            "ffprobe", "-v", "error", "-print_format", "json", "-show_format", "-show_streams", "-i", target,
        ).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        // Coroutine timeouts cannot interrupt a blocking pipe read, so kill a hung ffprobe ourselves.
        CompletableFuture.delayedExecutor(INSPECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .execute { process.destroyForcibly() }
        try {
            // Feed stdin on a separate thread so a full stdout pipe can never deadlock us.
            val feeder = input?.let { src ->
                Thread { runCatching { process.outputStream.use { src.copyTo(it) } } }
                    .apply { isDaemon = true; start() }
            }
            if (input == null) process.outputStream.close()
            val json = process.inputStream.bufferedReader().readText()
            feeder?.join(INSPECT_TIMEOUT_MS)
            return if (process.waitFor() == 0) parseFfprobeJson(json, extension) else null
        } finally {
            process.destroy()
        }
    }

    /** Pure: maps ffprobe's JSON (`-show_format -show_streams`) to [MediaInfo]; null when nothing useful. */
    internal fun parseFfprobeJson(json: String, fileExtension: String? = null): MediaInfo? = runCatching {
        val root = JSONObject(json)
        val format = root.optJSONObject("format")
        val formatName = format?.text("format_name")
        val videos = ArrayList<VideoTrackInfo>()
        val audios = ArrayList<AudioTrackInfo>()
        val subtitles = ArrayList<SubtitleTrackInfo>()
        var audioStreamTags: JSONObject? = null

        val streams = root.optJSONArray("streams")
        for (i in 0 until (streams?.length() ?: 0)) {
            val stream = streams?.optJSONObject(i) ?: continue
            val codecName = stream.text("codec_name") ?: continue
            val tags = stream.optJSONObject("tags")
            val language = friendlyStreamLanguage(tags?.text("language"))
            val label = tags?.text("title")
            val profile = stream.text("profile")?.takeUnless { it == "unknown" }
            val bitrate = stream.positiveLong("bit_rate")
            when (stream.text("codec_type")) {
                // Embedded cover art is reported as a video stream; it is not a video track.
                "video" -> if (stream.optJSONObject("disposition")?.optInt("attached_pic") != 1) {
                    videos.add(
                        VideoTrackInfo(
                            codec = MediaFormatters.friendlyCodecName(videoMime(codecName)),
                            codecProfile = profile,
                            width = stream.positiveInt("width"),
                            height = stream.positiveInt("height"),
                            rotationDegrees = rotationOf(stream),
                            pixelAspectRatio = ratioOf(stream.text("sample_aspect_ratio"), ':') ?: 1f,
                            frameRate = ratioOf(stream.text("avg_frame_rate"), '/'),
                            bitrateBps = bitrate,
                            bitDepth = stream.positiveInt("bits_per_raw_sample"),
                            colorSpace = stream.text("color_space")?.takeUnless { it == "unknown" },
                            colorTransfer = stream.text("color_transfer")?.takeUnless { it == "unknown" },
                            colorRange = stream.text("color_range")?.takeUnless { it == "unknown" },
                            language = language,
                            label = label,
                        ),
                    )
                }
                "audio" -> {
                    if (audioStreamTags == null) audioStreamTags = tags
                    audios.add(
                        AudioTrackInfo(
                            codec = MediaFormatters.friendlyCodecName(audioMime(codecName)),
                            codecProfile = profile,
                            channelCount = stream.positiveInt("channels"),
                            sampleRateHz = stream.positiveInt("sample_rate"),
                            bitDepth = stream.positiveInt("bits_per_raw_sample")
                                ?: stream.positiveInt("bits_per_sample"),
                            bitrateBps = bitrate,
                            language = language,
                            label = label,
                        ),
                    )
                }
                "subtitle" -> subtitles.add(
                    SubtitleTrackInfo(
                        codec = MediaFormatters.friendlyCodecName(subtitleMime(codecName)),
                        language = language,
                        label = label,
                    ),
                )
            }
        }

        val extension = fileExtension?.takeIf { it.isNotBlank() }
            ?: format?.text("filename")?.substringAfterLast('.', "")?.takeIf { it.isNotBlank() }
        val hasTracks = videos.isNotEmpty() || audios.isNotEmpty() || subtitles.isNotEmpty()
        MediaInfo(
            container = if (formatName == null && !hasTracks) {
                null
            } else {
                MediaFormatters.friendlyContainerName(
                    containerMime(formatName, extension, hasVideo = videos.isNotEmpty()),
                    extension,
                )
            },
            durationUs = format?.text("duration")?.toDoubleOrNull()
                ?.let { (it * 1_000_000.0).toLong() }
                ?.takeIf { it > 0L },
            overallBitrateBps = format?.positiveLong("bit_rate"),
            videoTracks = videos,
            audioTracks = audios,
            subtitleTracks = subtitles,
            // Ogg files carry their tags on the audio stream rather than the container.
            tags = tagsOf(audioStreamTags.takeIf { formatName == "ogg" }, format?.optJSONObject("tags")),
        ).takeUnless { it.isEmpty }
    }.getOrNull()

    private fun JSONObject.text(key: String): String? = optString(key).trim().takeIf { it.isNotEmpty() }

    private fun JSONObject.positiveInt(key: String): Int? = text(key)?.toIntOrNull()?.takeIf { it > 0 }

    private fun JSONObject.positiveLong(key: String): Long? = text(key)?.toLongOrNull()?.takeIf { it > 0L }

    private fun ratioOf(raw: String?, separator: Char): Float? {
        val parts = raw?.split(separator) ?: return null
        if (parts.size != 2) return null
        val num = parts[0].toFloatOrNull() ?: return null
        val den = parts[1].toFloatOrNull() ?: return null
        return (num / den).takeIf { it.isFinite() && it > 0f }
    }

    private fun rotationOf(stream: JSONObject): Int {
        val sideData = stream.optJSONArray("side_data_list")
        val fromSideData = (0 until (sideData?.length() ?: 0)).firstNotNullOfOrNull { i ->
            sideData?.optJSONObject(i)?.text("rotation")?.toDoubleOrNull()
        }
        val degrees = fromSideData
            ?: stream.optJSONObject("tags")?.text("rotate")?.toDoubleOrNull()
            ?: 0.0
        return abs(degrees).toInt() % 360
    }

    private fun friendlyStreamLanguage(code: String?): String? {
        if (code == null) return null
        return MediaFormatters.friendlyLanguage(ISO3_LANGUAGES[code.lowercase(Locale.US)] ?: code)
    }

    private fun tagsOf(streamTags: JSONObject?, formatTags: JSONObject?): MediaTags? {
        // Tag keys come in any case (`TITLE`, `title`); container tags win over stream tags.
        val byKey = HashMap<String, String>()
        for (source in listOfNotNull(streamTags, formatTags)) {
            for (key in source.keySet()) {
                source.text(key)?.let { byKey[key.lowercase(Locale.US)] = it }
            }
        }
        val tags = MediaTags(
            title = byKey["title"],
            artist = byKey["artist"] ?: byKey["album_artist"],
            album = byKey["album"],
            year = byKey["date"]?.take(4),
            genre = byKey["genre"],
            encoder = byKey["encoder"] ?: byKey["encoded_by"],
        )
        return tags.takeUnless { it.isEmpty }
    }

    private fun containerMime(formatName: String?, extension: String?, hasVideo: Boolean): String? =
        when (formatName) {
            "mov,mp4,m4a,3gp,3g2,mj2" -> if (hasVideo) MimeTypes.VIDEO_MP4 else MimeTypes.AUDIO_MP4
            "matroska,webm" -> if (extension.equals("webm", ignoreCase = true)) {
                if (hasVideo) MimeTypes.VIDEO_WEBM else MimeTypes.AUDIO_WEBM
            } else {
                if (hasVideo) MimeTypes.VIDEO_MATROSKA else MimeTypes.AUDIO_MATROSKA
            }
            "avi" -> MimeTypes.VIDEO_AVI
            "flv" -> MimeTypes.VIDEO_FLV
            "mpegts" -> MimeTypes.VIDEO_MP2T
            "mpeg" -> MimeTypes.VIDEO_PS
            "ogg" -> if (hasVideo) MimeTypes.VIDEO_OGG else MimeTypes.AUDIO_OGG
            "wav" -> MimeTypes.AUDIO_WAV
            "mp3" -> MimeTypes.AUDIO_MPEG
            "flac" -> MimeTypes.AUDIO_FLAC
            else -> null
        }

    private fun videoMime(codecName: String): String = when (codecName) {
        "h264" -> MimeTypes.VIDEO_H264
        "hevc" -> MimeTypes.VIDEO_H265
        "av1" -> MimeTypes.VIDEO_AV1
        "vp9" -> MimeTypes.VIDEO_VP9
        "vp8" -> MimeTypes.VIDEO_VP8
        "mpeg4" -> MimeTypes.VIDEO_MP4V
        "mpeg2video" -> MimeTypes.VIDEO_MPEG2
        "mpeg1video" -> MimeTypes.VIDEO_MPEG
        "h263" -> MimeTypes.VIDEO_H263
        "mjpeg" -> MimeTypes.VIDEO_MJPEG
        else -> "video/$codecName"
    }

    private fun audioMime(codecName: String): String = when (codecName) {
        "aac" -> MimeTypes.AUDIO_AAC
        "mp3" -> MimeTypes.AUDIO_MPEG
        "mp2" -> MimeTypes.AUDIO_MPEG_L2
        "mp1" -> MimeTypes.AUDIO_MPEG_L1
        "flac" -> MimeTypes.AUDIO_FLAC
        "opus" -> MimeTypes.AUDIO_OPUS
        "vorbis" -> MimeTypes.AUDIO_VORBIS
        "ac3" -> MimeTypes.AUDIO_AC3
        "eac3" -> MimeTypes.AUDIO_E_AC3
        "truehd" -> MimeTypes.AUDIO_TRUEHD
        "dts" -> MimeTypes.AUDIO_DTS
        "alac" -> MimeTypes.AUDIO_ALAC
        "amr_nb" -> MimeTypes.AUDIO_AMR_NB
        "amr_wb" -> MimeTypes.AUDIO_AMR_WB
        "ac4" -> MimeTypes.AUDIO_AC4
        else -> if (codecName.startsWith("pcm_")) MimeTypes.AUDIO_RAW else "audio/$codecName"
    }

    private fun subtitleMime(codecName: String): String = when (codecName) {
        "subrip" -> MimeTypes.APPLICATION_SUBRIP
        "ass", "ssa" -> MimeTypes.TEXT_SSA
        "webvtt" -> MimeTypes.TEXT_VTT
        "hdmv_pgs_subtitle" -> MimeTypes.APPLICATION_PGS
        "dvd_subtitle" -> MimeTypes.APPLICATION_VOBSUB
        "dvb_subtitle" -> MimeTypes.APPLICATION_DVBSUBS
        "mov_text" -> MimeTypes.APPLICATION_TX3G
        "ttml" -> MimeTypes.APPLICATION_TTML
        "eia_608" -> MimeTypes.APPLICATION_CEA608
        else -> "text/$codecName"
    }

    internal fun computeOverallBitrate(
        fileSizeBytes: Long,
        durationUs: Long?,
        trackBitrates: List<Long>,
    ): Long? {
        if (fileSizeBytes > 0L && durationUs != null && durationUs > 0L) {
            val bits = fileSizeBytes.toDouble() * 8.0
            val seconds = durationUs.toDouble() / 1_000_000.0
            val bps = (bits / seconds).toLong()
            if (bps > 0L) return bps
        }
        val summed = trackBitrates.filter { it > 0L }.sum()
        return summed.takeIf { it > 0L }
    }
}

/** Pure formatting helpers for [MediaInfo] fields (unit-tested on JVM). */
object MediaFormatters {

    /** Formats [durationUs] as `H:MM:SS`, `M:SS`, or `0:04.5` for very short clips. */
    fun formatDuration(durationUs: Long): String {
        if (durationUs < 0L) return ""
        val totalMs = durationUs / 1_000L
        val totalSec = totalMs / 1_000L
        val hours = totalSec / 3600L
        val minutes = (totalSec % 3600L) / 60L
        val seconds = totalSec % 60L
        return when {
            hours > 0L -> "%d:%02d:%02d".format(Locale.US, hours, minutes, seconds)
            totalSec < 10L && (totalMs % 1000L) >= 50L -> {
                val tenths = (totalMs % 1000L) / 100L
                if (tenths > 0L) "0:%02d.%d".format(Locale.US, seconds, tenths)
                else "0:%02d".format(Locale.US, seconds)
            }
            else -> "%d:%02d".format(Locale.US, minutes, seconds)
        }
    }

    /** Formats [bps] as `8.5 Mbps`, `320 kbps`, or `512 bps`. */
    fun formatBitrate(bps: Long): String = when {
        bps >= 1_000_000L -> {
            val mbps = bps / 1_000_000.0
            val formatted = "%.2f".format(Locale.US, mbps).trimEnd('0').trimEnd('.')
            "$formatted Mbps"
        }
        bps >= 1_000L -> "${(bps + 500L) / 1_000L} kbps"
        else -> "$bps bps"
    }

    /** Formats [fps] as `24 fps`, `60 fps`, `23.98 fps`, `29.97 fps`, etc. */
    fun formatFrameRate(fps: Float): String {
        if (!fps.isFinite() || fps <= 0f) return "0 fps"
        if (fps >= 1_000_000f) {
            val formatted = "%.2f".format(Locale.US, fps).trimEnd('0').trimEnd('.')
            return "$formatted fps"
        }
        val rounded = fps.roundToInt()
        return if (abs(fps - rounded) < 0.01f) {
            "$rounded fps"
        } else {
            val formatted = "%.2f".format(Locale.US, fps).trimEnd('0').trimEnd('.')
            "$formatted fps"
        }
    }

    /** Formats video dimensions, aspect ratio, rotation, and non-square pixel aspect ratio. */
    fun formatResolution(
        width: Int,
        height: Int,
        rotationDegrees: Int = 0,
        pixelAspectRatio: Float = 1f,
    ): String {
        val effectiveW = if (width > 0 && pixelAspectRatio.isFinite() && pixelAspectRatio > 0f && abs(pixelAspectRatio - 1f) > 0.01f) {
            (width.toDouble() * pixelAspectRatio.toDouble()).coerceIn(1.0, Int.MAX_VALUE.toDouble()).toInt()
        } else {
            width
        }
        val ratio = formatAspectRatio(effectiveW, height)
        val parts = ArrayList<String>(3)
        parts.add("$width × $height")
        if (ratio != null) parts.add("($ratio)")
        val normRot = ((rotationDegrees % 360) + 360) % 360
        if (normRot != 0) parts.add("rotated ${normRot}°")
        return parts.joinToString(" ")
    }

    internal fun formatAspectRatio(w: Int, h: Int): String? {
        if (w <= 0 || h <= 0) return null
        val g = gcd(w, h)
        val rw = w / g
        val rh = h / g
        return if (rw <= 21 && rh <= 21) {
            "$rw:$rh"
        } else {
            val dec = w.toDouble() / h.toDouble()
            val formatted = "%.2f".format(Locale.US, dec).trimEnd('0').trimEnd('.')
            "$formatted:1"
        }
    }

    private fun gcd(a: Int, b: Int): Int {
        var x = abs(a.toLong())
        var y = abs(b.toLong())
        while (y != 0L) {
            val t = x % y
            x = y
            y = t
        }
        return if (x <= 0L || x > Int.MAX_VALUE.toLong()) 1 else x.toInt()
    }

    /** Formats audio channel counts into familiar layout names. */
    fun formatChannels(count: Int): String = when (count) {
        1 -> "1 (Mono)"
        2 -> "2 (Stereo)"
        6 -> "6 (5.1)"
        8 -> "8 (7.1)"
        else -> "$count ch"
    }

    /** Formats audio sample rate in kHz or Hz (e.g., `48 kHz`, `44.1 kHz`). */
    fun formatSampleRate(hz: Int): String = when {
        hz >= 1000 && hz % 1000 == 0 -> "${hz / 1000} kHz"
        hz >= 1000 -> {
            val formatted = "%.2f".format(Locale.US, hz / 1000.0).trimEnd('0').trimEnd('.')
            "$formatted kHz"
        }
        else -> "$hz Hz"
    }

    /** Formats video color metadata (bit depth, color space, transfer / HDR, range). */
    fun formatColorSummary(track: VideoTrackInfo): String? {
        val parts = listOfNotNull(
            track.bitDepth?.let { "$it-bit" },
            track.colorSpace,
            track.colorTransfer,
            track.colorRange,
        )
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    /** Formats a codec display string, appending the RFC 6381 profile/level string when informative. */
    fun formatCodec(codec: String, codecProfile: String?): String =
        if (!codecProfile.isNullOrBlank() && !codec.contains(codecProfile, ignoreCase = true)) {
            "$codec ($codecProfile)"
        } else {
            codec
        }

    /** Maps Media3 MIME types to human-readable codec names. */
    fun friendlyCodecName(mimeType: String?, codecs: String? = null): String {
        val mime = mimeType?.lowercase(Locale.US) ?: return codecs?.takeIf { it.isNotBlank() } ?: "Unknown"
        return when (mime) {
            MimeTypes.VIDEO_H264 -> "H.264 / AVC"
            MimeTypes.VIDEO_H265 -> "H.265 / HEVC"
            MimeTypes.VIDEO_AV1 -> "AV1"
            MimeTypes.VIDEO_VP9 -> "VP9"
            MimeTypes.VIDEO_VP8 -> "VP8"
            MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision"
            MimeTypes.VIDEO_MP4V -> "MPEG-4 Visual"
            MimeTypes.VIDEO_MPEG2 -> "MPEG-2"
            MimeTypes.VIDEO_MPEG -> "MPEG-1"
            MimeTypes.VIDEO_H263 -> "H.263"
            MimeTypes.VIDEO_MJPEG -> "Motion JPEG"
            MimeTypes.VIDEO_APV -> "APV"
            MimeTypes.AUDIO_AAC -> "AAC"
            MimeTypes.AUDIO_MPEG -> "MP3"
            MimeTypes.AUDIO_MPEG_L1 -> "MPEG-1 Layer I"
            MimeTypes.AUDIO_MPEG_L2 -> "MPEG-1 Layer II"
            MimeTypes.AUDIO_OPUS -> "Opus"
            MimeTypes.AUDIO_VORBIS -> "Vorbis"
            MimeTypes.AUDIO_FLAC -> "FLAC"
            MimeTypes.AUDIO_RAW -> "PCM"
            MimeTypes.AUDIO_ALAC -> "ALAC"
            MimeTypes.AUDIO_AC3 -> "Dolby Digital (AC-3)"
            MimeTypes.AUDIO_E_AC3 -> "Dolby Digital Plus (E-AC-3)"
            MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Digital Plus w/ Atmos"
            MimeTypes.AUDIO_AC4 -> "Dolby AC-4"
            MimeTypes.AUDIO_DTS -> "DTS"
            MimeTypes.AUDIO_DTS_HD -> "DTS-HD"
            MimeTypes.AUDIO_DTS_EXPRESS -> "DTS Express"
            MimeTypes.AUDIO_TRUEHD -> "Dolby TrueHD"
            MimeTypes.AUDIO_AMR_NB -> "AMR-NB"
            MimeTypes.AUDIO_AMR_WB -> "AMR-WB"
            MimeTypes.AUDIO_WAV -> "WAV / PCM"
            MimeTypes.APPLICATION_SUBRIP -> "SubRip (SRT)"
            MimeTypes.TEXT_VTT -> "WebVTT"
            MimeTypes.TEXT_SSA -> "ASS / SSA"
            MimeTypes.APPLICATION_TX3G -> "TX3G"
            MimeTypes.APPLICATION_TTML -> "TTML"
            MimeTypes.APPLICATION_CEA608 -> "CEA-608"
            MimeTypes.APPLICATION_CEA708 -> "CEA-708"
            MimeTypes.APPLICATION_PGS -> "PGS"
            MimeTypes.APPLICATION_DVBSUBS -> "DVB Subtitles"
            MimeTypes.APPLICATION_VOBSUB -> "VobSub"
            else -> mime.substringAfter('/').uppercase(Locale.US)
        }
    }

    /** Maps Media3 container MIME types (or file extension fallback) to human-readable container names. */
    fun friendlyContainerName(containerMimeType: String?, fileExtension: String? = null): String? {
        val fromMime = when (containerMimeType?.lowercase(Locale.US)) {
            MimeTypes.VIDEO_MP4, MimeTypes.AUDIO_MP4 -> "MP4"
            MimeTypes.VIDEO_MATROSKA, MimeTypes.AUDIO_MATROSKA -> "Matroska (MKV)"
            MimeTypes.VIDEO_WEBM, MimeTypes.AUDIO_WEBM -> "WebM"
            "video/quicktime" -> "QuickTime (MOV)"
            MimeTypes.VIDEO_AVI -> "AVI"
            MimeTypes.VIDEO_MP2T -> "MPEG-TS"
            MimeTypes.VIDEO_PS -> "MPEG-PS"
            MimeTypes.VIDEO_FLV -> "FLV"
            MimeTypes.VIDEO_OGG, MimeTypes.AUDIO_OGG -> "Ogg"
            MimeTypes.AUDIO_MPEG -> "MP3"
            MimeTypes.AUDIO_FLAC -> "FLAC"
            MimeTypes.AUDIO_WAV, "audio/x-wav" -> "WAV"
            MimeTypes.VIDEO_H263, "video/3gpp", "audio/3gpp" -> "3GP"
            MimeTypes.AUDIO_AMR -> "AMR"
            else -> null
        }
        if (fromMime != null) return fromMime
        return when (fileExtension?.lowercase(Locale.US)) {
            "mp4", "m4v", "m4a" -> "MP4"
            "mkv", "mka" -> "Matroska (MKV)"
            "webm" -> "WebM"
            "mov" -> "QuickTime (MOV)"
            "avi" -> "AVI"
            "ts", "m2ts", "mts" -> "MPEG-TS"
            "3gp" -> "3GP"
            "mp3" -> "MP3"
            "wav" -> "WAV"
            "flac" -> "FLAC"
            "ogg", "oga", "ogv", "opus" -> "Ogg"
            "aac" -> "AAC (ADTS)"
            "amr" -> "AMR"
            else -> fileExtension?.uppercase(Locale.US)?.takeIf { it.isNotBlank() }
        }
    }

    /** Formats a BCP-47 / ISO-639 language tag into a display language name, ignoring undetermined tags. */
    fun friendlyLanguage(code: String?): String? {
        val trimmed = code?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (trimmed.equals("und", ignoreCase = true) || trimmed.equals("unknown", ignoreCase = true)) return null
        val display = Locale.forLanguageTag(trimmed).getDisplayLanguage(Locale.getDefault())
        return display.takeIf { it.isNotBlank() && !it.equals("und", ignoreCase = true) } ?: trimmed
    }

    /** Formats a multi-line plain-text summary suitable for clipboard copying. */
    fun formatSummary(info: MediaInfo): String = buildString {
        info.container?.let { appendLine("Container: $it") }
        info.durationUs?.let { appendLine("Duration: ${formatDuration(it)}") }
        info.overallBitrateBps?.let { appendLine("Bitrate: ${formatBitrate(it)}") }
        info.videoTracks.forEachIndexed { idx, v ->
            val header = if (info.videoTracks.size > 1) "Video #${idx + 1}" else "Video"
            appendLine("$header: ${formatCodec(v.codec, v.codecProfile)}")
            if (v.width != null && v.height != null) {
                appendLine("  Resolution: ${formatResolution(v.width, v.height, v.rotationDegrees, v.pixelAspectRatio)}")
            }
            v.frameRate?.let { appendLine("  Frame rate: ${formatFrameRate(it)}") }
            v.bitrateBps?.let { appendLine("  Bitrate: ${formatBitrate(it)}") }
            formatColorSummary(v)?.let { appendLine("  Color: $it") }
        }
        info.audioTracks.forEachIndexed { idx, a ->
            val header = if (info.audioTracks.size > 1) "Audio #${idx + 1}" else "Audio"
            appendLine("$header: ${formatCodec(a.codec, a.codecProfile)}")
            a.channelCount?.let { appendLine("  Channels: ${formatChannels(it)}") }
            a.sampleRateHz?.let { appendLine("  Sample rate: ${formatSampleRate(it)}") }
            a.bitDepth?.let { appendLine("  Bit depth: $it-bit") }
            a.bitrateBps?.let { appendLine("  Bitrate: ${formatBitrate(it)}") }
            a.language?.let { appendLine("  Language: $it") }
        }
        if (info.subtitleTracks.isNotEmpty()) {
            val subs = info.subtitleTracks.joinToString(", ") { s ->
                val name = listOfNotNull(s.language, s.label).firstOrNull()
                if (name != null) "$name (${s.codec})" else s.codec
            }
            appendLine("Subtitles: $subs")
        }
        info.tags?.let { t ->
            t.title?.let { appendLine("Title: $it") }
            t.artist?.let { appendLine("Artist: $it") }
            t.album?.let { appendLine("Album: $it") }
            t.year?.let { appendLine("Year: $it") }
            t.genre?.let { appendLine("Genre: $it") }
            t.encoder?.let { appendLine("Encoder: $it") }
        }
    }.trimEnd()
}
