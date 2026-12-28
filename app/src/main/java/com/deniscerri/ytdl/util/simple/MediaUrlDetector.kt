package com.deniscerri.ytdl.util.simple

import java.net.URI
import java.net.URLEncoder
import java.util.Locale

/**
 * Pure-Kotlin detector for playable/downloadable media URLs across supported consumer platforms
 * (YouTube, Instagram, TikTok, Facebook), plus clipboard URL extraction and omnibox resolution.
 */
object MediaUrlDetector {

    sealed class OmniboxAction {
        data class LoadUrl(val url: String) : OmniboxAction()
        data class DownloadOrLoadUrl(val url: String) : OmniboxAction()
        data class SearchYouTube(val searchUrl: String, val query: String) : OmniboxAction()
    }

    private val URL_REGEX = Regex("""https?://[^\s<>"'`]+""", RegexOption.IGNORE_CASE)
    private val TRAILING_PUNCTUATION = charArrayOf('.', ',', ')', ']', '}', ';', '!', '?')

    private val YOUTUBE_HOSTS = setOf(
        "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com"
    )
    private val YOUTUBE_SHORT_HOSTS = setOf("youtu.be", "www.youtu.be")
    private val INSTAGRAM_HOSTS = setOf("instagram.com", "www.instagram.com", "m.instagram.com")
    private val TIKTOK_HOSTS = setOf(
        "tiktok.com", "www.tiktok.com", "m.tiktok.com", "vm.tiktok.com", "vt.tiktok.com"
    )
    private val FACEBOOK_HOSTS = setOf(
        "facebook.com", "www.facebook.com", "m.facebook.com", "web.facebook.com", "fb.watch"
    )

    /**
     * Returns `true` ONLY for specific playable/downloadable media URLs, returning `false` for
     * home feeds, search results, channel profiles, login pages, or blank inputs.
     */
    fun isDownloadableMediaUrl(url: String?): Boolean {
        val trimmed = url?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host?.lowercase(Locale.US)?.removeSuffix(".") ?: return false
        val path = uri.rawPath.orEmpty().lowercase(Locale.US)
        val query = uri.rawQuery.orEmpty()

        return when {
            host in YOUTUBE_SHORT_HOSTS -> {
                val idSegment = path.trimStart('/').substringBefore('/')
                idSegment.isNotBlank()
            }

            host in YOUTUBE_HOSTS -> isYouTubeMediaPath(path, query)

            host in INSTAGRAM_HOSTS -> isInstagramMediaPath(path)

            host in TIKTOK_HOSTS -> isTikTokMediaPath(host, path)

            host in FACEBOOK_HOSTS -> isFacebookMediaPath(host, path, query)

            else -> false
        }
    }

    /**
     * Extracts the first valid `http(s)://` URL from arbitrary clipboard or share text,
     * stripping common trailing punctuation.
     */
    fun extractFirstSupportedUrl(rawText: String?): String? {
        if (rawText.isNullOrBlank()) return null
        val match = URL_REGEX.find(rawText) ?: return null
        val cleaned = match.value.trimEnd(*TRAILING_PUNCTUATION)
        val uri = runCatching { URI(cleaned) }.getOrNull() ?: return null
        val host = uri.host?.lowercase(Locale.US) ?: return null
        return if (host.contains(".")) cleaned else null
    }

    /**
     * Returns `true` if the URL belongs to a supported platform host or is a downloadable media URL.
     */
    fun isSupportedPlatformUrl(url: String?): Boolean {
        if (isDownloadableMediaUrl(url)) return true
        val uri = runCatching { URI(url?.trim().orEmpty()) }.getOrNull() ?: return false
        val host = uri.host?.lowercase(Locale.US) ?: return false
        return host in YOUTUBE_HOSTS ||
            host in YOUTUBE_SHORT_HOSTS ||
            host in INSTAGRAM_HOSTS ||
            host in TIKTOK_HOSTS ||
            host in FACEBOOK_HOSTS
    }

    /**
     * Resolves user omnibox input into a downloadable media URL, a general web URL, or a
     * YouTube mobile search URL.
     */
    fun resolveOmniboxInput(input: String): OmniboxAction {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) {
            return OmniboxAction.LoadUrl("https://m.youtube.com")
        }

        val extractedUrl = extractFirstSupportedUrl(trimmed)
        if (extractedUrl != null) {
            return if (isDownloadableMediaUrl(extractedUrl)) {
                OmniboxAction.DownloadOrLoadUrl(extractedUrl)
            } else {
                OmniboxAction.LoadUrl(extractedUrl)
            }
        }

        // Bare domain like "youtube.com/watch?v=abc" or "m.youtube.com"
        if (!trimmed.contains(" ") && trimmed.contains(".")) {
            val candidate = "https://$trimmed"
            val uri = runCatching { URI(candidate) }.getOrNull()
            if (uri?.host?.contains(".") == true) {
                return if (isDownloadableMediaUrl(candidate)) {
                    OmniboxAction.DownloadOrLoadUrl(candidate)
                } else {
                    OmniboxAction.LoadUrl(candidate)
                }
            }
        }

        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        return OmniboxAction.SearchYouTube(
            searchUrl = "https://m.youtube.com/results?search_query=$encoded",
            query = trimmed
        )
    }

    private fun isYouTubeMediaPath(path: String, query: String): Boolean {
        if (path == "/watch" || path == "/watch/") {
            return hasNonEmptyQueryParam(query, "v")
        }
        if (path.startsWith("/shorts/") && path.removePrefix("/shorts/").substringBefore('/').isNotBlank()) {
            return true
        }
        if (path.startsWith("/live/") && path.removePrefix("/live/").substringBefore('/').isNotBlank()) {
            return true
        }
        return false
    }

    private fun isInstagramMediaPath(path: String): Boolean {
        val prefixes = listOf("/reel/", "/reels/", "/p/", "/tv/", "/stories/")
        return prefixes.any { prefix ->
            path.startsWith(prefix) && path.removePrefix(prefix).substringBefore('/').isNotBlank()
        }
    }

    private fun isTikTokMediaPath(host: String, path: String): Boolean {
        if (host == "vm.tiktok.com" || host == "vt.tiktok.com") {
            return path.trimStart('/').substringBefore('/').isNotBlank()
        }
        if (path.startsWith("/t/") && path.removePrefix("/t/").substringBefore('/').isNotBlank()) {
            return true
        }
        // /@username/video/12345 or /@username/photo/12345
        val segments = path.trim('/').split('/')
        return segments.size >= 3 &&
            segments[0].startsWith("@") &&
            (segments[1] == "video" || segments[1] == "photo") &&
            segments[2].isNotBlank()
    }

    private fun isFacebookMediaPath(host: String, path: String, query: String): Boolean {
        if (host == "fb.watch") {
            return path.trimStart('/').substringBefore('/').isNotBlank()
        }
        if (path == "/watch" || path == "/watch/") {
            return hasNonEmptyQueryParam(query, "v") || path.startsWith("/watch/")
        }
        if (path.startsWith("/reel/") && path.removePrefix("/reel/").substringBefore('/').isNotBlank()) {
            return true
        }
        if (path.contains("/videos/") && path.substringAfter("/videos/").substringBefore('/').isNotBlank()) {
            return true
        }
        if (path.startsWith("/share/v/") && path.removePrefix("/share/v/").substringBefore('/').isNotBlank()) {
            return true
        }
        if (path.startsWith("/share/r/") && path.removePrefix("/share/r/").substringBefore('/').isNotBlank()) {
            return true
        }
        return false
    }

    private fun hasNonEmptyQueryParam(rawQuery: String, key: String): Boolean {
        if (rawQuery.isBlank()) return false
        return rawQuery.split('&').any { pair ->
            val parts = pair.split('=', limit = 2)
            parts.size == 2 && parts[0].equals(key, ignoreCase = true) && parts[1].isNotBlank()
        }
    }
}
