package com.deniscerri.ytdl

import com.deniscerri.ytdl.util.simple.QuickSiteCatalog
import com.deniscerri.ytdl.util.simple.QuickSiteId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickSiteCatalogTest {

    @Test
    fun defaultSitesContainsEightBalancedTilesEndingWithPasteLink() {
        val sites = QuickSiteCatalog.defaultSites
        assertEquals(8, sites.size)
        assertEquals(QuickSiteId.YOUTUBE, sites.first().id)
        assertEquals(QuickSiteId.PASTE_LINK, sites.last().id)
        assertTrue(sites.last().isPasteAction)
        assertEquals(null, sites.last().url)
        assertTrue(sites.dropLast(1).all { !it.isPasteAction && it.url?.startsWith("https://") == true })
    }

    @Test
    fun extractCleanHostStripsSubdomainsAndPaths() {
        assertEquals("youtube.com", QuickSiteCatalog.extractCleanHost("https://m.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("instagram.com", QuickSiteCatalog.extractCleanHost("https://www.instagram.com/reel/abc123/"))
        assertEquals("facebook.com", QuickSiteCatalog.extractCleanHost("https://mobile.facebook.com/video"))
        assertEquals("x.com", QuickSiteCatalog.extractCleanHost("x.com/user/status/123"))
        assertEquals("", QuickSiteCatalog.extractCleanHost("about:blank"))
        assertEquals("", QuickSiteCatalog.extractCleanHost("   "))
        assertEquals("", QuickSiteCatalog.extractCleanHost(null))
    }

    @Test
    fun isLaunchpadUrlDetectsEmptyAndAboutBlank() {
        assertTrue(QuickSiteCatalog.isLaunchpadUrl(null))
        assertTrue(QuickSiteCatalog.isLaunchpadUrl(""))
        assertTrue(QuickSiteCatalog.isLaunchpadUrl("about:blank"))
        assertFalse(QuickSiteCatalog.isLaunchpadUrl("https://m.youtube.com"))
    }
}
