package com.deniscerri.ytdl

import com.deniscerri.ytdl.database.enums.DownloadType
import com.deniscerri.ytdl.database.models.AudioPreferences
import com.deniscerri.ytdl.database.models.DownloadItem
import com.deniscerri.ytdl.database.models.Format
import com.deniscerri.ytdl.database.models.VideoPreferences
import com.deniscerri.ytdl.util.simple.FriendlyErrorKind
import com.deniscerri.ytdl.util.simple.SimpleDownloadUiHelper
import com.deniscerri.ytdl.util.simple.SimpleQualityOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SimpleDownloadUiHelperTest {

    private fun sampleBaseDownloadItem(): DownloadItem = DownloadItem(
        id = 0L,
        url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
        title = "Sample Video",
        author = "Sample Channel",
        thumb = "",
        duration = "08:42",
        type = DownloadType.video,
        format = Format(),
        container = "",
        downloadSections = "",
        allFormats = mutableListOf(),
        downloadPath = "/storage/emulated/0/Download/DownTube",
        website = "youtube",
        downloadSize = "",
        playlistTitle = "",
        audioPreferences = AudioPreferences(),
        videoPreferences = VideoPreferences(recodeVideo = true, compatibilityMode = true),
        extraCommands = "",
        customFileNameTemplate = "",
        SaveThumb = false,
        status = "Queued",
        downloadStartTime = 0L,
        logID = null
    )

    @Test
    fun parseDurationToSeconds_handlesAllFormatsSafely() {
        assertEquals(522L, SimpleDownloadUiHelper.parseDurationToSeconds("08:42"))
        assertEquals(3725L, SimpleDownloadUiHelper.parseDurationToSeconds("1:02:05"))
        assertEquals(45L, SimpleDownloadUiHelper.parseDurationToSeconds("45"))
        assertEquals(0L, SimpleDownloadUiHelper.parseDurationToSeconds(""))
        assertEquals(0L, SimpleDownloadUiHelper.parseDurationToSeconds(null))
        assertEquals(0L, SimpleDownloadUiHelper.parseDurationToSeconds("LIVE"))
    }

    @Test
    fun formatFileSize_formatsBytesKbMbGbCleanly() {
        assertEquals("", SimpleDownloadUiHelper.formatFileSize(0L))
        assertEquals("512 B", SimpleDownloadUiHelper.formatFileSize(512L))
        assertEquals("850 KB", SimpleDownloadUiHelper.formatFileSize(850_000L))
        assertEquals("24.5 MB", SimpleDownloadUiHelper.formatFileSize(24_500_000L))
        assertEquals("1.50 GB", SimpleDownloadUiHelper.formatFileSize(1_500_000_000L))
    }

    @Test
    fun buildDownloadItem_videoDashSetsPairedAudioAndDisablesRecode() {
        val videoFmt = Format(format_id = "137", container = "mp4", vcodec = "avc1.640028", acodec = "none", _height = "1080")
        val audioFmt = Format(format_id = "140", container = "m4a", vcodec = "none", acodec = "mp4a.40.2", tbr = "128k")
        val option = SimpleQualityOption(
            id = "video_1080p",
            type = DownloadType.video,
            label = "1080p",
            badge = "Full HD",
            container = "mp4",
            height = 1080,
            audioBitrateKbps = 128,
            estimatedBytes = 48_000_000L,
            primaryFormat = videoFmt,
            pairedAudioFormat = audioFmt,
            requiresTranscode = false,
            isLastUsed = false
        )

        val configured = SimpleDownloadUiHelper.buildDownloadItem(sampleBaseDownloadItem(), option)
        assertEquals(DownloadType.video, configured.type)
        assertEquals("137", configured.format.format_id)
        assertEquals("mp4", configured.container)
        assertEquals(listOf("140"), configured.videoPreferences.audioFormatIDs)
        assertFalse(configured.videoPreferences.recodeVideo)
        assertFalse(configured.videoPreferences.compatibilityMode)
    }

    @Test
    fun buildDownloadItem_m4aFastDoesNotForceTranscodeBitrate() {
        val m4aFmt = Format(format_id = "140", container = "m4a", vcodec = "none", acodec = "mp4a.40.2", tbr = "128k")
        val option = SimpleQualityOption(
            id = "audio_m4a_fast",
            type = DownloadType.audio,
            label = "M4A Fast",
            badge = "Fast",
            container = "m4a",
            height = null,
            audioBitrateKbps = 128,
            estimatedBytes = 4_000_000L,
            primaryFormat = m4aFmt,
            pairedAudioFormat = null,
            requiresTranscode = false,
            isLastUsed = false
        )

        val base = sampleBaseDownloadItem().apply { audioPreferences.bitrate = "192K" }
        val configured = SimpleDownloadUiHelper.buildDownloadItem(base, option)
        assertEquals(DownloadType.audio, configured.type)
        assertEquals("m4a", configured.container)
        assertEquals("140", configured.format.format_id)
        assertEquals("", configured.audioPreferences.bitrate)
    }

    @Test
    fun buildDownloadItem_mp3320kSetsTranscodeBitrate() {
        val opusFmt = Format(format_id = "251", container = "webm", vcodec = "none", acodec = "opus", tbr = "160k")
        val option = SimpleQualityOption(
            id = "audio_mp3_320k",
            type = DownloadType.audio,
            label = "MP3 320K",
            badge = "HQ",
            container = "mp3",
            height = null,
            audioBitrateKbps = 320,
            estimatedBytes = 10_000_000L,
            primaryFormat = opusFmt,
            pairedAudioFormat = null,
            requiresTranscode = true,
            isLastUsed = false
        )

        val configured = SimpleDownloadUiHelper.buildDownloadItem(sampleBaseDownloadItem(), option)
        assertEquals(DownloadType.audio, configured.type)
        assertEquals("mp3", configured.container)
        assertEquals("251", configured.format.format_id)
        assertEquals("320K", configured.audioPreferences.bitrate)
    }

    @Test
    fun mapFriendlyError_categorizesNetworkAuthPrivateAndUnknown() {
        val networkErr = SimpleDownloadUiHelper.mapFriendlyError("java.net.SocketTimeoutException: connect timed out")
        assertEquals(FriendlyErrorKind.NETWORK, networkErr.kind)
        assertFalse(networkErr.isAuthRequired)

        val authErr = SimpleDownloadUiHelper.mapFriendlyError("ERROR: [youtube] Sign in to confirm your age. This video may be inappropriate")
        assertEquals(FriendlyErrorKind.AUTH_OR_AGE_RESTRICTED, authErr.kind)
        assertTrue(authErr.isAuthRequired)

        val privateErr = SimpleDownloadUiHelper.mapFriendlyError("ERROR: Private video. This video is unavailable")
        assertEquals(FriendlyErrorKind.PRIVATE_OR_UNAVAILABLE, privateErr.kind)
        assertFalse(privateErr.isAuthRequired)

        val genericErr = SimpleDownloadUiHelper.mapFriendlyError("Some unexpected internal trace")
        assertEquals(FriendlyErrorKind.GENERIC, genericErr.kind)
        assertFalse(genericErr.isAuthRequired)
    }

    @Test
    fun isStorageLow_respectsSafetyBufferAndUnknownSize() {
        val fiftyMb = SimpleDownloadUiHelper.STORAGE_SAFETY_BUFFER_BYTES
        assertFalse(SimpleDownloadUiHelper.isStorageLow(estimatedBytes = 0L, availableBytes = 10L))
        assertFalse(SimpleDownloadUiHelper.isStorageLow(estimatedBytes = 20_000_000L, availableBytes = 20_000_000L + fiftyMb))
        assertTrue(SimpleDownloadUiHelper.isStorageLow(estimatedBytes = 20_000_000L, availableBytes = 20_000_000L + fiftyMb - 1L))
    }
}
