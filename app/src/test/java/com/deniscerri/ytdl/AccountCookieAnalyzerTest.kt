package com.deniscerri.ytdl

import com.deniscerri.ytdl.util.simple.AccountCookieAnalyzer
import com.deniscerri.ytdl.util.simple.SupportedAccountProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountCookieAnalyzerTest {

    @Test
    fun parseRawCookieHeader_handlesMultiCookiesEqualsValuesAndBlanks() {
        assertTrue(AccountCookieAnalyzer.parseRawCookieHeader(null).isEmpty())
        assertTrue(AccountCookieAnalyzer.parseRawCookieHeader("   ").isEmpty())

        val parsed = AccountCookieAnalyzer.parseRawCookieHeader(
            "  SAPISID=abc==123/xyz; PREF=f6=40000000&tz=UTC; malformed ; =emptyName; LOGIN_INFO=AFmmF2swRAIg==  "
        )
        assertEquals(3, parsed.size)
        assertEquals("abc==123/xyz", parsed["SAPISID"])
        assertEquals("f6=40000000&tz=UTC", parsed["PREF"])
        assertEquals("AFmmF2swRAIg==", parsed["LOGIN_INFO"])
    }

    @Test
    fun isAuthenticated_youtubeRejectsAnonymousAndAcceptsRealAuthCookies() {
        val anonymousCookies = mapOf(
            "https://m.youtube.com" to "VISITOR_INFO1_LIVE=xyz123; PREF=tz=UTC; CONSENT=YES+1; GPS=1; YSC=abc"
        )
        assertFalse(AccountCookieAnalyzer.isAuthenticated(SupportedAccountProvider.YOUTUBE, anonymousCookies))

        val authenticatedCookies = mapOf(
            "https://m.youtube.com" to "VISITOR_INFO1_LIVE=xyz123; SAPISID=1700000000/AbCdEfGh; PREF=tz=UTC"
        )
        assertTrue(AccountCookieAnalyzer.isAuthenticated(SupportedAccountProvider.YOUTUBE, authenticatedCookies))

        val secure3pCookies = mapOf(
            "https://www.youtube.com" to "__Secure-3PAPISID=1700000000/ZyXwVuTs"
        )
        assertTrue(AccountCookieAnalyzer.isAuthenticated(SupportedAccountProvider.YOUTUBE, secure3pCookies))
    }

    @Test
    fun isAuthenticated_instagramTiktokAndFacebook() {
        assertFalse(
            AccountCookieAnalyzer.isAuthenticated(
                SupportedAccountProvider.INSTAGRAM,
                mapOf("https://www.instagram.com" to "csrftoken=abc; mid=def")
            )
        )
        assertTrue(
            AccountCookieAnalyzer.isAuthenticated(
                SupportedAccountProvider.INSTAGRAM,
                mapOf("https://www.instagram.com" to "csrftoken=abc; sessionid=12345%3Asecret")
            )
        )

        assertFalse(
            AccountCookieAnalyzer.isAuthenticated(
                SupportedAccountProvider.TIKTOK,
                mapOf("https://www.tiktok.com" to "tt_csrf_token=abc")
            )
        )
        assertTrue(
            AccountCookieAnalyzer.isAuthenticated(
                SupportedAccountProvider.TIKTOK,
                mapOf("https://www.tiktok.com" to "sessionid_ss=abcdef123456")
            )
        )

        // Facebook requires both c_user and xs
        assertFalse(
            AccountCookieAnalyzer.isAuthenticated(
                SupportedAccountProvider.FACEBOOK,
                mapOf("https://m.facebook.com" to "c_user=1000012345")
            )
        )
        assertTrue(
            AccountCookieAnalyzer.isAuthenticated(
                SupportedAccountProvider.FACEBOOK,
                mapOf("https://m.facebook.com" to "c_user=1000012345; xs=42%3AsecretToken")
            )
        )
    }

    @Test
    fun sanitizeUserAgentForGoogleLogin_stripsWvAndVersionTokens() {
        val rawAndroidWebViewUa =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/UQ1A.240205.002; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/126.0.6478.122 Mobile Safari/537.36"
        val sanitized = AccountCookieAnalyzer.sanitizeUserAgentForGoogleLogin(rawAndroidWebViewUa)

        assertFalse(sanitized.contains("; wv"))
        assertFalse(sanitized.contains("Version/4.0"))
        assertTrue(sanitized.contains("Chrome/126.0.6478.122"))
        assertTrue(sanitized.contains("Mobile Safari/537.36"))
    }

    @Test
    fun buildNetscapeCookiesText_generatesValidSevenColumnRows() {
        val cookiesByUrl = mapOf(
            "https://m.youtube.com" to "SAPISID=token123; PREF=tz=UTC",
            "https://accounts.google.com" to "SID=sid456"
        )
        val expiry = 1_900_000_000L
        val netscape = AccountCookieAnalyzer.buildNetscapeCookiesText(
            SupportedAccountProvider.YOUTUBE,
            cookiesByUrl,
            expiry
        )

        val dataLines = netscape.lines().filter { it.isNotBlank() && !it.startsWith("#") }
        assertEquals(3, dataLines.size)

        val sapisidCols = dataLines.first { it.contains("\tSAPISID\t") }.split('\t')
        assertEquals(7, sapisidCols.size)
        assertEquals(".youtube.com", sapisidCols[0])
        assertEquals("TRUE", sapisidCols[1])
        assertEquals("/", sapisidCols[2])
        assertEquals("TRUE", sapisidCols[3])
        assertEquals(expiry.toString(), sapisidCols[4])
        assertEquals("SAPISID", sapisidCols[5])
        assertEquals("token123", sapisidCols[6])

        assertTrue(AccountCookieAnalyzer.isNetscapeContentAuthenticated(SupportedAccountProvider.YOUTUBE, netscape))
    }

    @Test
    fun shouldKeepCookiesEnabled_andRedactCookiesForLogs() {
        assertTrue(AccountCookieAnalyzer.shouldKeepCookiesEnabled(1))
        assertTrue(AccountCookieAnalyzer.shouldKeepCookiesEnabled(3))
        assertFalse(AccountCookieAnalyzer.shouldKeepCookiesEnabled(0))

        val redacted = AccountCookieAnalyzer.redactCookiesForLogs("SAPISID=secret123; SID=other456")
        assertFalse(redacted.contains("secret123"))
        assertFalse(redacted.contains("other456"))
        assertTrue(redacted.contains("SAPISID=<redacted>"))
    }

    @Test
    fun providerFromUrl_infersPlatformCorrectly() {
        assertEquals(SupportedAccountProvider.YOUTUBE, SupportedAccountProvider.fromUrl("https://www.youtube.com/watch?v=abc"))
        assertEquals(SupportedAccountProvider.YOUTUBE, SupportedAccountProvider.fromUrl("https://youtu.be/abc"))
        assertEquals(SupportedAccountProvider.INSTAGRAM, SupportedAccountProvider.fromUrl("https://www.instagram.com/reel/123"))
        assertEquals(SupportedAccountProvider.TIKTOK, SupportedAccountProvider.fromUrl("https://www.tiktok.com/@user/video/123"))
        assertEquals(SupportedAccountProvider.FACEBOOK, SupportedAccountProvider.fromUrl("https://www.facebook.com/watch/?v=123"))
        assertEquals(SupportedAccountProvider.YOUTUBE, SupportedAccountProvider.fromUrl("https://example.com/video"))
    }
}
