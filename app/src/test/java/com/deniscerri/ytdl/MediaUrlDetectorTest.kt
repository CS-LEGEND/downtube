package com.deniscerri.ytdl

import com.deniscerri.ytdl.util.simple.MediaUrlDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaUrlDetectorTest {

    @Test
    fun youtubeMediaUrlsAreDetected() {
        assertTrue(MediaUrlDetector.isDownloadableMediaUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertTrue(MediaUrlDetector.isDownloadableMediaUrl("https://m.youtube.com/watch?v=abc123&t=42s"))
        assertTrue(MediaUrlDetector.isDownloadableMediaUrl("https://m.youtube.com/shorts/xyz987"))
        assertTrue(MediaUrlDetector.isDownloadableMediaUrl("https://www.youtube.com/live/liveStreamId"))
        assertTrue(MediaUrlDetector.isDownloadableMediaUrl("https://youtu.be/dQw4w9WgXcQ"))
        assertTrue(MediaUrlDetector.isDownloadableMediaUrl("https://music.youtube.com/watch?v=songId123"))
    }

    @Test
    fun youtubeNonMediaPagesAreRejected() {
        assertFalse(MediaUrlDetector.isDownloadableMediaUrl("https://m.youtube.com/"))
        assertFalse(MediaUrlDetector.isDownloadableMediaUrl("https://www.youtube.com/results?search_query=lofi"))
        assertFalse(MediaUrlDetector.isDownloadableMediaUrl("https://m.youtube.com/feed/subscriptions"))
        assertFalse(MediaUrlDetector.isDownloadableMediaUrl("https://www.youtube.com/@mkbhd"))
        assertFalse(MediaUrlDetector.isDownloadableMediaUrl("https://accounts.google.com/ServiceLogin"))
        assertFalse(MediaUrlDetector.isDownloadableMediaUrl(""))
        assertFalse(MediaUrlDetector.isDownloadableMediaUrl(null))
    }

    @Test
    fun instagramTiktokFacebookMediaUrlsAreDetected() {
        assertTrue(MediaUrlDetector.isDownloadableMediaUrl("https://www.instagram.com/reel/Cx123456/"))
        assertTrue(MediaUrlDetector.isDownloadableMediaUrl("https://www.instagram.com/p/Cx999999/"))
        assertFalse(MediaUrlDetector.isDownloadableMediaUrl("https://www.instagram.com/explore/"))

        assertTrue(MediaUrlDetector.isDownloadableMediaUrl("https://www.tiktok.com/@creator/video/7234567890"))
        assertTrue(MediaUrlDetector.isDownloadableMediaUrl("https://vm.tiktok.com/ZM8abc123/"))
        assertTrue(MediaUrlDetector.isDownloadableMediaUrl("https://vt.tiktok.com/ZS8xyz/"))
        assertFalse(MediaUrlDetector.isDownloadableMediaUrl("https://www.tiktok.com/foryou"))

        assertTrue(MediaUrlDetector.isDownloadableMediaUrl("https://www.facebook.com/watch/?v=123456789"))
        assertTrue(MediaUrlDetector.isDownloadableMediaUrl("https://www.facebook.com/reel/987654321"))
        assertTrue(MediaUrlDetector.isDownloadableMediaUrl("https://fb.watch/abcDEF123/"))
        assertFalse(MediaUrlDetector.isDownloadableMediaUrl("https://m.facebook.com/"))
    }

    @Test
    fun extractFirstSupportedUrlExtractsCleanUrlFromMixedText() {
        assertEquals(
            "https://youtu.be/abc123",
            MediaUrlDetector.extractFirstSupportedUrl("Check this out https://youtu.be/abc123!")
        )
        assertEquals(
            "https://www.instagram.com/reel/C12345/",
            MediaUrlDetector.extractFirstSupportedUrl("Look: (https://www.instagram.com/reel/C12345/).")
        )
        assertNull(MediaUrlDetector.extractFirstSupportedUrl("Just some plain text without links"))
    }

    @Test
    fun resolveOmniboxInputDistinguishesMediaUrlGeneralUrlAndSearchQuery() {
        val mediaAction = MediaUrlDetector.resolveOmniboxInput("https://youtu.be/abc123")
        assertTrue(mediaAction is MediaUrlDetector.OmniboxAction.DownloadOrLoadUrl)
        assertEquals("https://youtu.be/abc123", (mediaAction as MediaUrlDetector.OmniboxAction.DownloadOrLoadUrl).url)

        val loadAction = MediaUrlDetector.resolveOmniboxInput("https://m.youtube.com")
        assertTrue(loadAction is MediaUrlDetector.OmniboxAction.LoadUrl)

        val searchAction = MediaUrlDetector.resolveOmniboxInput("lofi hip hop beats")
        assertTrue(searchAction is MediaUrlDetector.OmniboxAction.SearchYouTube)
        assertEquals(
            "https://m.youtube.com/results?search_query=lofi+hip+hop+beats",
            (searchAction as MediaUrlDetector.OmniboxAction.SearchYouTube).searchUrl
        )
    }
}
