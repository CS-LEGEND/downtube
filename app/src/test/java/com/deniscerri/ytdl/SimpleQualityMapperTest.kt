package com.deniscerri.ytdl

import com.deniscerri.ytdl.database.enums.DownloadType
import com.deniscerri.ytdl.database.models.Format
import com.deniscerri.ytdl.util.simple.SimpleQualityMapper
import com.deniscerri.ytdl.util.simple.StickyQualityPreference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SimpleQualityMapperTest {

    private fun videoDash(
        id: String,
        height: Int,
        vcodec: String,
        container: String,
        filesize: Long,
        tbr: String
    ) = Format(
        format_id = id,
        container = container,
        vcodec = vcodec,
        acodec = "none",
        filesize = filesize,
        format_note = "${height}p",
        tbr = tbr,
        _height = height.toString()
    )

    private fun audioStream(
        id: String,
        container: String,
        acodec: String,
        filesize: Long,
        tbr: String
    ) = Format(
        format_id = id,
        container = container,
        vcodec = "none",
        acodec = acodec,
        filesize = filesize,
        format_note = "$tbr Audio",
        tbr = tbr
    )

    @Test
    fun map_deduplicatesVideoTiersAndPrioritizesAvc1OverVp9OverAv01() {
        val formats = listOf(
            // 1080p: av01, vp9, avc1 -> should pick avc1 (137)
            videoDash("399", 1080, "av01.0.08M.08", "mp4", 18_000_000L, "1800k"),
            videoDash("248", 1080, "vp9", "webm", 22_000_000L, "2200k"),
            videoDash("137", 1080, "avc1.640028", "mp4", 25_000_000L, "2500k"),
            // 1440p: av01, vp9 only -> should pick vp9 (271)
            videoDash("400", 1440, "av01.0.12M.08", "mp4", 40_000_000L, "4000k"),
            videoDash("271", 1440, "vp9", "webm", 45_000_000L, "4500k"),
            // 720p: avc1
            videoDash("136", 720, "avc1.4d401f", "mp4", 12_000_000L, "1200k"),
            // Audio streams
            audioStream("140", "m4a", "mp4a.40.2", 3_000_000L, "128k"),
            audioStream("251", "webm", "opus", 3_800_000L, "160k")
        )

        val catalog = SimpleQualityMapper.map(formats, durationSeconds = 180L, sticky = null)

        assertEquals(listOf(720, 1080, 1440), catalog.videoOptions.map { it.height })

        val opt720 = catalog.videoOptions.first { it.height == 720 }
        val opt1080 = catalog.videoOptions.first { it.height == 1080 }
        val opt1440 = catalog.videoOptions.first { it.height == 1440 }

        assertEquals("137", opt1080.primaryFormat.format_id)
        assertEquals("mp4", opt1080.container)
        assertEquals("Full HD", opt1080.badge)
        assertEquals("140", opt1080.pairedAudioFormat?.format_id)
        assertEquals(25_000_000L + 3_000_000L, opt1080.estimatedBytes)
        assertFalse(opt1080.requiresTranscode)

        assertEquals("271", opt1440.primaryFormat.format_id)
        assertEquals("2K", opt1440.badge)
        assertEquals("251", opt1440.pairedAudioFormat?.format_id)
        assertEquals(45_000_000L + 3_800_000L, opt1440.estimatedBytes)

        assertEquals("HD", opt720.badge)
        assertEquals("video_720p", catalog.recommendedOptionId)
        assertTrue(catalog.videoOptions.none { it.isLastUsed })
        assertTrue(catalog.audioOptions.none { it.isLastUsed })
    }

    @Test
    fun map_estimatesBytesFromBitrateAndDurationWhenFilesizeIsZero() {
        val formats = listOf(
            videoDash("136", 720, "avc1.4d401f", "mp4", filesize = 0L, tbr = "1000k"),
            audioStream("140", "m4a", "mp4a.40.2", filesize = 0L, tbr = "128k")
        )

        val catalog = SimpleQualityMapper.map(formats, durationSeconds = 80L, sticky = null)
        val opt720 = catalog.videoOptions.single()

        // (1000 * 1000 / 8) * 80 = 10_000_000 bytes for video
        // (128 * 1000 / 8) * 80 = 1_280_000 bytes for audio
        assertEquals(11_280_000L, opt720.estimatedBytes)

        val m4aOpt = catalog.audioOptions.first { it.id == SimpleQualityMapper.OPTION_ID_AUDIO_M4A_FAST }
        assertEquals(1_280_000L, m4aOpt.estimatedBytes)
        assertFalse(m4aOpt.requiresTranscode)

        val mp3128 = catalog.audioOptions.first { it.id == SimpleQualityMapper.OPTION_ID_AUDIO_MP3_128K }
        val mp3320 = catalog.audioOptions.first { it.id == SimpleQualityMapper.OPTION_ID_AUDIO_MP3_320K }
        assertTrue(mp3128.requiresTranscode)
        assertTrue(mp3320.requiresTranscode)
        assertEquals(1_280_000L, mp3128.estimatedBytes)
        assertEquals(3_200_000L, mp3320.estimatedBytes)
    }

    @Test
    fun map_progressiveMuxedVideoDoesNotDoubleCountAudioSize() {
        val progressive = Format(
            format_id = "18",
            container = "mp4",
            vcodec = "avc1.42001E",
            acodec = "mp4a.40.2",
            filesize = 9_000_000L,
            format_note = "360p",
            tbr = "600k",
            _height = "360"
        )
        val audio = audioStream("140", "m4a", "mp4a.40.2", 3_000_000L, "128k")

        val catalog = SimpleQualityMapper.map(listOf(progressive, audio), durationSeconds = 120L)
        val opt360 = catalog.videoOptions.single()
        assertNull(opt360.pairedAudioFormat)
        assertEquals(9_000_000L, opt360.estimatedBytes)
    }

    @Test
    fun map_marksStickyVideoOptionAndFallsBackToClosestLowerTier() {
        val formats = listOf(
            videoDash("135", 480, "avc1.4d401f", "mp4", 6_000_000L, "600k"),
            videoDash("136", 720, "avc1.4d401f", "mp4", 12_000_000L, "1200k"),
            audioStream("140", "m4a", "mp4a.40.2", 2_000_000L, "128k")
        )
        val sticky = StickyQualityPreference(
            downloadType = DownloadType.video,
            videoHeight = 1080,
            container = "mp4"
        )

        val catalog = SimpleQualityMapper.map(formats, durationSeconds = 100L, sticky = sticky)
        assertEquals("video_720p", catalog.recommendedOptionId)
        assertTrue(catalog.videoOptions.first { it.id == "video_720p" }.isLastUsed)
        assertFalse(catalog.videoOptions.first { it.id == "video_480p" }.isLastUsed)
        assertTrue(catalog.audioOptions.none { it.isLastUsed })
    }

    @Test
    fun map_marksStickyAudioOptionForMp3AndM4a() {
        val formats = listOf(
            videoDash("136", 720, "avc1.4d401f", "mp4", 12_000_000L, "1200k"),
            audioStream("140", "m4a", "mp4a.40.2", 2_000_000L, "128k"),
            audioStream("251", "webm", "opus", 2_600_000L, "160k")
        )

        val mp3Sticky = StickyQualityPreference(
            downloadType = DownloadType.audio,
            audioBitrateKbps = 320,
            container = "mp3"
        )
        val mp3Catalog = SimpleQualityMapper.map(formats, durationSeconds = 100L, sticky = mp3Sticky)
        assertEquals(SimpleQualityMapper.OPTION_ID_AUDIO_MP3_320K, mp3Catalog.recommendedOptionId)
        assertTrue(mp3Catalog.audioOptions.first { it.id == SimpleQualityMapper.OPTION_ID_AUDIO_MP3_320K }.isLastUsed)
        assertTrue(mp3Catalog.videoOptions.none { it.isLastUsed })

        val m4aSticky = StickyQualityPreference(
            downloadType = DownloadType.audio,
            audioBitrateKbps = 128,
            container = "m4a"
        )
        val m4aCatalog = SimpleQualityMapper.map(formats, durationSeconds = 100L, sticky = m4aSticky)
        assertEquals(SimpleQualityMapper.OPTION_ID_AUDIO_M4A_FAST, m4aCatalog.recommendedOptionId)
        assertTrue(m4aCatalog.audioOptions.first { it.id == SimpleQualityMapper.OPTION_ID_AUDIO_M4A_FAST }.isLastUsed)
    }

    @Test
    fun map_handlesVerticalPortraitShortsResolutionsCorrectly() {
        fun portraitVideo(id: String, width: Int, height: Int, note: String, vcodec: String, container: String, filesize: Long) =
            Format(
                format_id = id,
                container = container,
                vcodec = vcodec,
                acodec = "none",
                filesize = filesize,
                format_note = note,
                tbr = "1500k",
                _width = width.toString(),
                _height = height.toString()
            )

        val formats = listOf(
            portraitVideo("137", 1080, 1920, "1080p", "avc1.640028", "mp4", 72_600_000L),
            portraitVideo("248", 1080, 1920, "1080p", "vp9", "webm", 49_000_000L),
            portraitVideo("136", 720, 1280, "720p", "avc1.4d401f", "mp4", 23_000_000L),
            portraitVideo("135", 480, 854, "480p", "avc1.4d401f", "mp4", 16_400_000L),
            portraitVideo("134", 360, 640, "360p", "avc1.4d401f", "mp4", 10_600_000L),
            portraitVideo("133", 240, 426, "240p", "avc1.4d401f", "mp4", 4_300_000L),
            portraitVideo("160", 144, 256, "144p", "avc1.4d401f", "mp4", 2_000_000L),
            audioStream("140", "m4a", "mp4a.40.2", 2_600_000L, "128k")
        )

        val catalog = SimpleQualityMapper.map(formats, durationSeconds = 55L, sticky = null)
        assertEquals(listOf(240, 360, 480, 720, 1080), catalog.videoOptions.map { it.height })
        assertEquals("137", catalog.videoOptions.first { it.height == 1080 }.primaryFormat.format_id)
        assertEquals("video_720p", catalog.recommendedOptionId)
    }

    @Test
    fun map_handlesEmptyFormatsGracefully() {
        val catalog = SimpleQualityMapper.map(emptyList(), durationSeconds = 60L, sticky = null)
        assertTrue(catalog.audioOptions.isEmpty())
        assertTrue(catalog.videoOptions.isEmpty())
        assertNull(catalog.recommendedOptionId)
    }
}
