package com.deniscerri.ytdl.util.simple

import com.deniscerri.ytdl.database.enums.DownloadType
import com.deniscerri.ytdl.database.models.DownloadItem
import java.util.Locale

enum class FriendlyErrorKind {
    NETWORK,
    PRIVATE_OR_UNAVAILABLE,
    AUTH_OR_AGE_RESTRICTED,
    UNSUPPORTED_URL,
    NO_FORMATS,
    GENERIC
}

data class FriendlyErrorMessage(
    val kind: FriendlyErrorKind,
    val title: String,
    val subtitle: String,
    val isAuthRequired: Boolean = false
)

/**
 * Pure-Kotlin presentation and mapping helpers for [com.deniscerri.ytdl.ui.downloadcard.SimpleDownloadBottomSheetDialog].
 * Kept free of Android framework dependencies so all parsing, formatting, error translation,
 * and DownloadItem wiring rules are 100% JVM unit-testable.
 */
object SimpleDownloadUiHelper {

    const val STORAGE_SAFETY_BUFFER_BYTES: Long = 50L * 1024L * 1024L

    /**
     * Parses `"MM:SS"`, `"HH:MM:SS"`, or raw seconds (e.g. `"45"`) into total seconds.
     * Returns `0L` safely for blank, null, `"LIVE"`, or unparseable strings.
     */
    fun parseDurationToSeconds(duration: String?): Long {
        val raw = duration?.trim().orEmpty()
        if (raw.isBlank()) return 0L
        if (raw.equals("live", ignoreCase = true) || raw.equals("n/a", ignoreCase = true)) return 0L

        if (raw.contains(":")) {
            val parts = raw.split(":")
            if (parts.size !in 2..3) return 0L
            val nums = parts.map { it.trim().toLongOrNull() ?: return 0L }
            if (nums.any { it < 0L }) return 0L
            return when (nums.size) {
                2 -> nums[0] * 60L + nums[1]
                3 -> nums[0] * 3600L + nums[1] * 60L + nums[2]
                else -> 0L
            }
        }

        val asSeconds = raw.toLongOrNull() ?: return 0L
        return if (asSeconds > 0L) asSeconds else 0L
    }

    /**
     * Formats byte counts into clean human-readable labels (e.g. `"850 KB"`, `"24.5 MB"`, `"1.50 GB"`).
     * Returns `""` for unknown or non-positive values (`<= 0`).
     */
    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        return when {
            bytes < 1_000L -> "$bytes B"
            bytes < 1_000_000L -> String.format(Locale.US, "%.0f KB", bytes / 1_000.0)
            bytes < 1_000_000_000L -> String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)
            else -> String.format(Locale.US, "%.2f GB", bytes / 1_000_000_000.0)
        }
    }

    /**
     * Applies the Milestone 2 handoff contract to configure [baseItem] for [option].
     */
    fun buildDownloadItem(baseItem: DownloadItem, option: SimpleQualityOption): DownloadItem {
        baseItem.type = option.type
        baseItem.format = option.primaryFormat
        baseItem.container = option.container

        when (option.type) {
            DownloadType.video -> {
                val pairedAudioIds = option.pairedAudioFormat?.let { arrayListOf(it.format_id) } ?: arrayListOf()
                baseItem.videoPreferences.audioFormatIDs = pairedAudioIds
                baseItem.videoPreferences.recodeVideo = false
                baseItem.videoPreferences.compatibilityMode = false
            }
            DownloadType.audio -> {
                baseItem.audioPreferences.bitrate =
                    if (option.requiresTranscode && option.audioBitrateKbps != null && option.audioBitrateKbps > 0) {
                        "${option.audioBitrateKbps}K"
                    } else {
                        ""
                    }
            }
            else -> Unit
        }

        return baseItem
    }

    /**
     * Translates raw yt-dlp / NewPipe / network errors into concise plain-English messages.
     * Detects auth / age-restricted errors via [FriendlyErrorMessage.isAuthRequired] so Milestone 4
     * can attach a 1-tap "Sign in to YouTube" button directly inside the error card.
     */
    fun mapFriendlyError(rawError: String?): FriendlyErrorMessage {
        val text = rawError?.trim().orEmpty().lowercase(Locale.US)

        if (text.isBlank()) {
            return FriendlyErrorMessage(
                kind = FriendlyErrorKind.GENERIC,
                title = "Couldn't load download options",
                subtitle = "Try again or open Advanced Options to download directly."
            )
        }

        if (containsAny(
                text,
                "sign in to confirm",
                "confirm your age",
                "age-restricted",
                "age restricted",
                "login required",
                "sign in",
                "not a bot",
                "cookies",
                "members-only",
                "members only",
                "authentication"
            )
        ) {
            return FriendlyErrorMessage(
                kind = FriendlyErrorKind.AUTH_OR_AGE_RESTRICTED,
                title = "Sign-in required for this video",
                subtitle = "This video is age-restricted or requires a signed-in account. Try Advanced Options or check your cookies.",
                isAuthRequired = true
            )
        }

        if (containsAny(
                text,
                "private video",
                "video unavailable",
                "this video is unavailable",
                "has been removed",
                "removed by the uploader",
                "deleted",
                "copyright",
                "not available in your country",
                "geo-restricted",
                "http error 404",
                "404 not found"
            )
        ) {
            return FriendlyErrorMessage(
                kind = FriendlyErrorKind.PRIVATE_OR_UNAVAILABLE,
                title = "Video is unavailable",
                subtitle = "It may be private, deleted, or restricted in your region."
            )
        }

        if (containsAny(
                text,
                "timed out",
                "timeout",
                "unable to resolve host",
                "no address associated",
                "network is unreachable",
                "connection reset",
                "connection refused",
                "failed to connect",
                "socketexception",
                "unknownhostexception",
                "offline",
                "http error 502",
                "http error 503",
                "http error 504"
            )
        ) {
            return FriendlyErrorMessage(
                kind = FriendlyErrorKind.NETWORK,
                title = "Connection issue",
                subtitle = "Check your internet connection and tap Retry."
            )
        }

        if (containsAny(
                text,
                "unsupported url",
                "no suitable extractor",
                "not a valid url",
                "unsupported site"
            )
        ) {
            return FriendlyErrorMessage(
                kind = FriendlyErrorKind.UNSUPPORTED_URL,
                title = "Link not supported here",
                subtitle = "Open Advanced Options to try downloading with custom settings."
            )
        }

        if (containsAny(text, "no formats", "no usable formats", "empty formats")) {
            return FriendlyErrorMessage(
                kind = FriendlyErrorKind.NO_FORMATS,
                title = "No downloadable qualities found",
                subtitle = "Tap Retry or open Advanced Options to pick a format manually."
            )
        }

        return FriendlyErrorMessage(
            kind = FriendlyErrorKind.GENERIC,
            title = "Couldn't load download options",
            subtitle = "Something went wrong while checking this link. Tap Retry or open Advanced Options."
        )
    }

    /**
     * Returns `true` when [estimatedBytes] is known (`> 0`) and [availableBytes] is less than
     * `estimatedBytes + 50 MB` safety buffer.
     */
    fun isStorageLow(estimatedBytes: Long, availableBytes: Long): Boolean {
        if (estimatedBytes <= 0L) return false
        return availableBytes < (estimatedBytes + STORAGE_SAFETY_BUFFER_BYTES)
    }

    private fun containsAny(haystack: String, vararg needles: String): Boolean =
        needles.any { haystack.contains(it) }
}
