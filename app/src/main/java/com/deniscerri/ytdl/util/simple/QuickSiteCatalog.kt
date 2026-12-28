package com.deniscerri.ytdl.util.simple

import java.net.URI
import java.util.Locale

enum class QuickSiteId {
    YOUTUBE,
    INSTAGRAM,
    TIKTOK,
    FACEBOOK,
    X,
    SOUNDCLOUD,
    VIMEO,
    PASTE_LINK
}

data class QuickSiteTile(
    val id: QuickSiteId,
    val url: String?,
    val shortBadge: String,
    val isPasteAction: Boolean = false
)

/**
 * Pure-Kotlin catalog and URL host utilities for the Discover Quick-Sites Launchpad.
 */
object QuickSiteCatalog {

    val defaultSites: List<QuickSiteTile> = listOf(
        QuickSiteTile(QuickSiteId.YOUTUBE, "https://m.youtube.com", "YT"),
        QuickSiteTile(QuickSiteId.INSTAGRAM, "https://www.instagram.com", "IG"),
        QuickSiteTile(QuickSiteId.TIKTOK, "https://www.tiktok.com", "TT"),
        QuickSiteTile(QuickSiteId.FACEBOOK, "https://m.facebook.com", "FB"),
        QuickSiteTile(QuickSiteId.X, "https://x.com", "X"),
        QuickSiteTile(QuickSiteId.SOUNDCLOUD, "https://m.soundcloud.com", "SC"),
        QuickSiteTile(QuickSiteId.VIMEO, "https://vimeo.com", "VM"),
        QuickSiteTile(QuickSiteId.PASTE_LINK, null, "+", isPasteAction = true)
    )

    /**
     * Extracts a clean, consumer-friendly host label (e.g., "youtube.com", "tiktok.com")
     * from a full URL, stripping protocol, "www.", "m.", and "mobile." prefixes.
     */
    fun extractCleanHost(url: String?): String {
        val trimmed = url?.trim().orEmpty()
        if (trimmed.isBlank() || trimmed.equals("about:blank", ignoreCase = true)) return ""
        val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val rawHost = runCatching { URI(withScheme).host }.getOrNull().orEmpty()
        if (rawHost.isBlank()) return ""
        return rawHost
            .lowercase(Locale.US)
            .removePrefix("www.")
            .removePrefix("mobile.")
            .removePrefix("m.")
    }

    fun isLaunchpadUrl(url: String?): Boolean {
        val trimmed = url?.trim().orEmpty()
        return trimmed.isBlank() || trimmed.equals("about:blank", ignoreCase = true)
    }
}
