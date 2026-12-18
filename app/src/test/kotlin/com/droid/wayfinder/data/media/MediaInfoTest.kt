// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MediaInfoTest {

    @Test
    fun formatDurationHandlesShortMinutesAndHours() {
        assertEquals("", MediaFormatters.formatDuration(-1L))
        assertEquals("0:00", MediaFormatters.formatDuration(0L))
        assertEquals("0:04.5", MediaFormatters.formatDuration(4_500_000L))
        assertEquals("0:09", MediaFormatters.formatDuration(9_000_000L))
        assertEquals("0:42", MediaFormatters.formatDuration(42_000_000L))
        assertEquals("3:05", MediaFormatters.formatDuration(185_000_000L))
        assertEquals("1:23:45", MediaFormatters.formatDuration((3600L + 23L * 60L + 45L) * 1_000_000L))
    }

    @Test
    fun formatBitrateFormatsBpsKbpsAndMbps() {
        assertEquals("512 bps", MediaFormatters.formatBitrate(512L))
        assertEquals("192 kbps", MediaFormatters.formatBitrate(192_000L))
        assertEquals("320 kbps", MediaFormatters.formatBitrate(320_000L))
        assertEquals("4.25 Mbps", MediaFormatters.formatBitrate(4_250_000L))
        assertEquals("8.5 Mbps", MediaFormatters.formatBitrate(8_500_000L))
        assertEquals("12 Mbps", MediaFormatters.formatBitrate(12_000_000L))
    }

    @Test
    fun formatFrameRateFormatsIntegerAndFractionalRates() {
        assertEquals("24 fps", MediaFormatters.formatFrameRate(24f))
        assertEquals("30 fps", MediaFormatters.formatFrameRate(29.999f))
        assertEquals("60 fps", MediaFormatters.formatFrameRate(60f))
        assertEquals("23.98 fps", MediaFormatters.formatFrameRate(23.976f))
        assertEquals("29.97 fps", MediaFormatters.formatFrameRate(29.97f))
    }

    @Test
    fun formatResolutionIncludesAspectRatioAndRotation() {
        assertEquals("1920 × 1080 (16:9)", MediaFormatters.formatResolution(1920, 1080))
        assertEquals("3840 × 2160 (16:9)", MediaFormatters.formatResolution(3840, 2160))
        assertEquals("1080 × 1920 (9:16)", MediaFormatters.formatResolution(1080, 1920))
        assertEquals("1280 × 960 (4:3)", MediaFormatters.formatResolution(1280, 960))
        assertEquals("1920 × 1080 (16:9) rotated 90°", MediaFormatters.formatResolution(1920, 1080, rotationDegrees = 90))
        assertEquals("2560 × 1080 (2.37:1)", MediaFormatters.formatResolution(2560, 1080))
    }

    @Test
    fun formatChannelsAndSampleRate() {
        assertEquals("1 (Mono)", MediaFormatters.formatChannels(1))
        assertEquals("2 (Stereo)", MediaFormatters.formatChannels(2))
        assertEquals("6 (5.1)", MediaFormatters.formatChannels(6))
        assertEquals("8 (7.1)", MediaFormatters.formatChannels(8))
        assertEquals("4 ch", MediaFormatters.formatChannels(4))

        assertEquals("48 kHz", MediaFormatters.formatSampleRate(48_000))
        assertEquals("44.1 kHz", MediaFormatters.formatSampleRate(44_100))
        assertEquals("96 kHz", MediaFormatters.formatSampleRate(96_000))
        assertEquals("800 Hz", MediaFormatters.formatSampleRate(800))
    }

    @Test
    fun friendlyCodecAndContainerNames() {
        assertEquals("H.264 / AVC", MediaFormatters.friendlyCodecName(MimeTypes.VIDEO_H264))
        assertEquals("H.265 / HEVC", MediaFormatters.friendlyCodecName(MimeTypes.VIDEO_H265))
        assertEquals("AV1", MediaFormatters.friendlyCodecName(MimeTypes.VIDEO_AV1))
        assertEquals("VP9", MediaFormatters.friendlyCodecName(MimeTypes.VIDEO_VP9))
        assertEquals("AAC", MediaFormatters.friendlyCodecName(MimeTypes.AUDIO_AAC))
        assertEquals("Opus", MediaFormatters.friendlyCodecName(MimeTypes.AUDIO_OPUS))
        assertEquals("FLAC", MediaFormatters.friendlyCodecName(MimeTypes.AUDIO_FLAC))
        assertEquals("SubRip (SRT)", MediaFormatters.friendlyCodecName(MimeTypes.APPLICATION_SUBRIP))
        assertEquals("H.264 / AVC (avc1.640028)", MediaFormatters.formatCodec("H.264 / AVC", "avc1.640028"))

        assertEquals("MP4", MediaFormatters.friendlyContainerName(MimeTypes.VIDEO_MP4))
        assertEquals("Matroska (MKV)", MediaFormatters.friendlyContainerName(MimeTypes.VIDEO_MATROSKA))
        assertEquals("WebM", MediaFormatters.friendlyContainerName(null, "webm"))
        assertEquals("FLAC", MediaFormatters.friendlyContainerName(null, "flac"))
        assertNull(MediaFormatters.friendlyLanguage("und"))
        assertNotNull(MediaFormatters.friendlyLanguage("en"))
    }

    @Test
    fun parseFfprobeJsonReadsMp4VideoAndAudioStreams() {
        val json = """
            {
              "streams": [
                {
                  "codec_name": "h264", "profile": "High", "codec_type": "video",
                  "width": 1920, "height": 1080, "sample_aspect_ratio": "1:1",
                  "avg_frame_rate": "30000/1001", "bit_rate": "8000000", "bits_per_raw_sample": "8",
                  "color_space": "bt709",
                  "side_data_list": [{ "side_data_type": "Display Matrix", "rotation": -90 }]
                },
                {
                  "codec_name": "aac", "profile": "LC", "codec_type": "audio",
                  "sample_rate": "48000", "channels": 2, "bits_per_sample": 0, "bit_rate": "128000",
                  "tags": { "language": "eng" }
                }
              ],
              "format": {
                "filename": "/tmp/clip.mp4", "format_name": "mov,mp4,m4a,3gp,3g2,mj2",
                "duration": "12.500000", "bit_rate": "8130000"
              }
            }
        """.trimIndent()

        val info = MediaInspector.parseFfprobeJson(json)!!
        assertEquals("MP4", info.container)
        assertEquals(12_500_000L, info.durationUs)
        assertEquals(8_130_000L, info.overallBitrateBps)

        val video = info.videoTracks.single()
        assertEquals("H.264 / AVC", video.codec)
        assertEquals("High", video.codecProfile)
        assertEquals(1920, video.width)
        assertEquals(1080, video.height)
        assertEquals(90, video.rotationDegrees)
        assertEquals(29.97f, video.frameRate!!, 0.001f)
        assertEquals(8, video.bitDepth)
        assertEquals("bt709", video.colorSpace)

        val audio = info.audioTracks.single()
        assertEquals("AAC", audio.codec)
        assertEquals(2, audio.channelCount)
        assertEquals(48_000, audio.sampleRateHz)
        assertNull(audio.bitDepth)
        assertEquals(128_000L, audio.bitrateBps)
        assertEquals(MediaFormatters.friendlyLanguage("en"), audio.language)
        assertNull(info.tags)
    }

    @Test
    fun parseFfprobeJsonReadsMp3TagsAndSkipsCoverArt() {
        val json = """
            {
              "streams": [
                { "codec_name": "mp3", "codec_type": "audio", "sample_rate": "44100", "channels": 2 },
                { "codec_name": "mjpeg", "codec_type": "video", "disposition": { "attached_pic": 1 } }
              ],
              "format": {
                "format_name": "mp3", "duration": "180.0",
                "tags": { "TITLE": "Track One", "ARTIST": "Artist Name", "album": "Album", "date": "2019-05-01" }
              }
            }
        """.trimIndent()

        val info = MediaInspector.parseFfprobeJson(json)!!
        assertEquals("MP3", info.container)
        assertEquals("MP3", info.audioTracks.single().codec)
        assertEquals(0, info.videoTracks.size)
        assertEquals(MediaTags(title = "Track One", artist = "Artist Name", album = "Album", year = "2019"), info.tags)
    }

    @Test
    fun parseFfprobeJsonReturnsNullForEmptyOrMalformedOutput() {
        assertNull(MediaInspector.parseFfprobeJson("{}"))
        assertNull(MediaInspector.parseFfprobeJson("not json"))
    }
}
