package com.deniscerri.ytdl

import com.deniscerri.ytdl.database.enums.DownloadType
import com.deniscerri.ytdl.database.models.Format
import com.deniscerri.ytdl.util.simple.StickyFormatResolver
import com.deniscerri.ytdl.util.simple.StickyQualityPreference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class StickyFormatResolverTest {

    private fun videoFormat(
        id: String,
        height: Int?,
        vcodec: String,
        container: String = "mp4",
        tbr: String = "2000k",
        filesize: Long = 20_000_000L,
        note: String = height?.let { "${it}p" } ?: "",
        acodec: String = "none"
    ) = Format(
        format_id = id,
        container = container,
        vcodec = vcodec,
        acodec = acodec,
        filesize = filesize,
        format_note = note,
        tbr = tbr,
        _height = height?.toString()
    )

    private fun audioFormat(
        id: String,
        container: String,
        acodec: String,
        tbr: String,
        filesize: Long = 3_000_000L,
        note: String = "$tbr Audio"
    ) = Format(
        format_id = id,
        container = container,
        vcodec = "none",
        acodec = acodec,
        filesize = filesize,
        format_note = note,
        tbr = tbr
    )

    @Test
    fun resolveVideoFormat_exactHeight_prefersAvc1Mp4OverVp9AndAv01() {
        val formats = listOf(
            videoFormat(id = "399", height = 1080, vcodec = "av01.0.08M.08", container = "mp4", tbr = "2400k"),
            videoFormat(id = "248", height = 1080, vcodec = "vp9", container = "webm", tbr = "2500k"),
            videoFormat(id = "137", height = 1080, vcodec = "avc1.640028", container = "mp4", tbr = "2200k"),
            videoFormat(id = "136", height = 720, vcodec = "avc1.4d401f", container = "mp4", tbr = "1200k")
        )
        val sticky = StickyQualityPreference(
            downloadType = DownloadType.video,
            videoHeight = 1080,
            container = "mp4"
        )

        val resolved = StickyFormatResolver.resolveVideoFormat(formats, sticky)
        assertNotNull(resolved)
        assertEquals("137", resolved!!.format_id)
    }

    @Test
    fun resolveVideoFormat_fallsBackToClosestLowerHeightWhenTargetUnavailable() {
        val formats = listOf(
            videoFormat(id = "134", height = 360, vcodec = "avc1.4d401e", container = "mp4"),
            videoFormat(id = "135", height = 480, vcodec = "avc1.4d401f", container = "mp4"),
            videoFormat(id = "136", height = 720, vcodec = "avc1.4d401f", container = "mp4")
        )
        val sticky = StickyQualityPreference(
            downloadType = DownloadType.video,
            videoHeight = 1080,
            container = "mp4"
        )

        val resolved = StickyFormatResolver.resolveVideoFormat(formats, sticky)
        assertNotNull(resolved)
        assertEquals("136", resolved!!.format_id)
    }

    @Test
    fun resolveVideoFormat_fallsBackToClosestHigherHeightWhenOnlyHigherAvailable() {
        val formats = listOf(
            videoFormat(id = "136", height = 720, vcodec = "avc1.4d401f", container = "mp4"),
            videoFormat(id = "137", height = 1080, vcodec = "avc1.640028", container = "mp4")
        )
        val sticky = StickyQualityPreference(
            downloadType = DownloadType.video,
            videoHeight = 480,
            container = "mp4"
        )

        val resolved = StickyFormatResolver.resolveVideoFormat(formats, sticky)
        assertNotNull(resolved)
        assertEquals("136", resolved!!.format_id)
    }

    @Test
    fun resolveVideoFormat_parsesHeightFromFormatNoteWhenHeightMissing() {
        val formats = listOf(
            videoFormat(id = "f720", height = null, vcodec = "avc1.4d401f", container = "mp4", note = "720p60"),
            videoFormat(id = "f1080", height = null, vcodec = "avc1.640028", container = "mp4", note = "1080p60")
        )
        val sticky = StickyQualityPreference(
            downloadType = DownloadType.video,
            videoHeight = 1080,
            container = "mp4"
        )

        val resolved = StickyFormatResolver.resolveVideoFormat(formats, sticky)
        assertNotNull(resolved)
        assertEquals("f1080", resolved!!.format_id)
    }

    @Test
    fun resolveAudioFormat_matchesM4aContainerAndClosestBitrate() {
        val formats = listOf(
            audioFormat(id = "139", container = "m4a", acodec = "mp4a.40.5", tbr = "48k"),
            audioFormat(id = "140", container = "m4a", acodec = "mp4a.40.2", tbr = "128k"),
            audioFormat(id = "251", container = "webm", acodec = "opus", tbr = "160k")
        )
        val sticky = StickyQualityPreference(
            downloadType = DownloadType.audio,
            audioBitrateKbps = 128,
            container = "m4a"
        )

        val resolved = StickyFormatResolver.resolveAudioFormat(formats, sticky)
        assertNotNull(resolved)
        assertEquals("140", resolved!!.format_id)
    }

    @Test
    fun resolveAudioFormat_mp3TargetSelectsClosestHighQualityNativeStream() {
        val formats = listOf(
            audioFormat(id = "139", container = "m4a", acodec = "mp4a.40.5", tbr = "48k"),
            audioFormat(id = "140", container = "m4a", acodec = "mp4a.40.2", tbr = "128k"),
            audioFormat(id = "251", container = "webm", acodec = "opus", tbr = "160k")
        )
        val sticky = StickyQualityPreference(
            downloadType = DownloadType.audio,
            audioBitrateKbps = 320,
            container = "mp3"
        )

        val resolved = StickyFormatResolver.resolveAudioFormat(formats, sticky)
        assertNotNull(resolved)
        assertEquals("251", resolved!!.format_id)
    }

    @Test
    fun extractVideoHeight_usesShortEdgeForVerticalPortraitVideos() {
        val portrait1080 = Format(
            format_id = "137",
            container = "mp4",
            vcodec = "avc1.640028",
            acodec = "none",
            format_note = "1080p",
            _width = "1080",
            _height = "1920"
        )
        val portrait720DimensionNote = Format(
            format_id = "136",
            container = "mp4",
            vcodec = "avc1.4d401f",
            acodec = "none",
            format_note = "720x1280"
        )
        assertEquals(1080, StickyFormatResolver.extractVideoHeight(portrait1080))
        assertEquals(720, StickyFormatResolver.extractVideoHeight(portrait720DimensionNote))
    }

    @Test
    fun resolveFormats_returnsNullOnEmptyListOrNullSticky() {
        val sample = listOf(videoFormat(id = "136", height = 720, vcodec = "avc1.4d401f"))
        assertNull(StickyFormatResolver.resolveVideoFormat(emptyList(), StickyQualityPreference(DownloadType.video, videoHeight = 720)))
        assertNull(StickyFormatResolver.resolveVideoFormat(sample, null))
        assertNull(StickyFormatResolver.resolveAudioFormat(emptyList(), StickyQualityPreference(DownloadType.audio, audioBitrateKbps = 128, container = "m4a")))
        assertNull(StickyFormatResolver.resolveAudioFormat(sample, null))
    }
}
