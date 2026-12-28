package com.deniscerri.ytdl

import com.deniscerri.ytdl.util.simple.ClipboardLinkGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClipboardLinkGuardTest {

    @Test
    fun detectsFreshUrlAndSuppressesAfterDismissOrHandle() {
        val guard = ClipboardLinkGuard()
        val url1 = "https://youtu.be/abc123"
        val url2 = "https://www.instagram.com/reel/Cx777/"

        assertEquals(url1, guard.evaluate("Watch this: $url1"))
        guard.dismiss(url1)
        assertNull(guard.evaluate("Watch this: $url1"))

        assertEquals(url2, guard.evaluate(url2))
        guard.markHandled(url2)
        assertNull(guard.evaluate(url2))
    }

    @Test
    fun ignoresNonMediaOrPlainTextClipboardContent() {
        val guard = ClipboardLinkGuard()
        assertNull(guard.evaluate("Hello world"))
        assertNull(guard.evaluate("https://m.youtube.com/"))
        assertNull(guard.evaluate(null))
    }
}
