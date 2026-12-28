package com.deniscerri.ytdl.util.simple

import java.util.Locale

/**
 * Supported platforms for 1-tap guided account sign-in and session management.
 * Pure Kotlin (zero Android framework imports) so all URL/cookie rules are JVM unit-testable.
 */
enum class SupportedAccountProvider(
    val id: String,
    val displayName: String,
    val loginUrl: String,
    val canonicalUrl: String,
    val primaryDomain: String,
    val postLoginHosts: List<String>,
    val cookieCaptureUrls: List<String>,
    val requiredAuthCookies: Set<String>,
    val requireAllAuthCookies: Boolean = false
) {
    YOUTUBE(
        id = "youtube",
        displayName = "YouTube",
        loginUrl = "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fm.youtube.com%2F",
        canonicalUrl = "https://youtube.com",
        primaryDomain = "youtube.com",
        postLoginHosts = listOf("youtube.com", "m.youtube.com", "www.youtube.com", "music.youtube.com"),
        cookieCaptureUrls = listOf(
            "https://www.youtube.com",
            "https://m.youtube.com",
            "https://youtube.com",
            "https://accounts.google.com",
            "https://google.com"
        ),
        requiredAuthCookies = setOf("SAPISID", "__Secure-3PAPISID", "LOGIN_INFO", "SID")
    ),
    INSTAGRAM(
        id = "instagram",
        displayName = "Instagram",
        loginUrl = "https://www.instagram.com/accounts/login/",
        canonicalUrl = "https://instagram.com",
        primaryDomain = "instagram.com",
        postLoginHosts = listOf("instagram.com", "www.instagram.com", "m.instagram.com"),
        cookieCaptureUrls = listOf(
            "https://www.instagram.com",
            "https://instagram.com"
        ),
        requiredAuthCookies = setOf("sessionid", "ds_user_id")
    ),
    TIKTOK(
        id = "tiktok",
        displayName = "TikTok",
        loginUrl = "https://www.tiktok.com/login",
        canonicalUrl = "https://tiktok.com",
        primaryDomain = "tiktok.com",
        postLoginHosts = listOf("tiktok.com", "www.tiktok.com", "m.tiktok.com"),
        cookieCaptureUrls = listOf(
            "https://www.tiktok.com",
            "https://m.tiktok.com",
            "https://tiktok.com"
        ),
        requiredAuthCookies = setOf("sessionid", "sessionid_ss", "sid_tt")
    ),
    FACEBOOK(
        id = "facebook",
        displayName = "Facebook",
        loginUrl = "https://m.facebook.com/login/",
        canonicalUrl = "https://facebook.com",
        primaryDomain = "facebook.com",
        postLoginHosts = listOf("facebook.com", "m.facebook.com", "www.facebook.com"),
        cookieCaptureUrls = listOf(
            "https://m.facebook.com",
            "https://www.facebook.com",
            "https://facebook.com"
        ),
        requiredAuthCookies = setOf("c_user", "xs"),
        requireAllAuthCookies = true
    );

    fun matchesDomain(urlOrDomain: String?): Boolean {
        val lower = urlOrDomain?.trim()?.lowercase(Locale.US).orEmpty()
        if (lower.isBlank()) return false
        return lower.contains(primaryDomain) ||
            (this == YOUTUBE && lower.contains("youtu.be")) ||
            (this == FACEBOOK && lower.contains("fb.watch"))
    }

    fun isPostLoginPage(url: String?): Boolean {
        val raw = url?.trim()?.lowercase(Locale.US).orEmpty()
        if (raw.isBlank()) return false
        val host = extractHost(raw) ?: return false
        val onProviderHost = postLoginHosts.any { host == it || host.endsWith(".$it") }
        if (!onProviderHost) return false
        // Avoid triggering while still on an explicit login/auth path on the same host
        return !raw.contains("/accounts/login") &&
            !raw.contains("/login") &&
            !raw.contains("/servicelogin") &&
            !raw.contains("/signin")
    }

    companion object {
        fun fromId(id: String?): SupportedAccountProvider? =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) }

        fun fromUrl(url: String?): SupportedAccountProvider {
            val lower = url?.trim()?.lowercase(Locale.US).orEmpty()
            return when {
                lower.contains("instagram.com") -> INSTAGRAM
                lower.contains("tiktok.com") -> TIKTOK
                lower.contains("facebook.com") || lower.contains("fb.watch") -> FACEBOOK
                else -> YOUTUBE
            }
        }

        internal fun extractHost(url: String): String? {
            val withoutScheme = url.substringAfter("://", url)
            val hostPort = withoutScheme.substringBefore("/").substringBefore("?").substringBefore("#")
            val host = hostPort.substringBefore(":").trim().lowercase(Locale.US)
            return host.takeIf { it.isNotBlank() && it.contains(".") }
        }
    }
}
