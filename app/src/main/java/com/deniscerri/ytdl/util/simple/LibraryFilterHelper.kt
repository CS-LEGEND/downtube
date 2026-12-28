package com.deniscerri.ytdl.util.simple

import com.deniscerri.ytdl.database.enums.DownloadType
import com.deniscerri.ytdl.database.models.HistoryItem
import java.util.Locale

/**
 * Pure-Kotlin filter and media-category classifier for the My Files consumer library.
 */
object LibraryFilterHelper {

    enum class FilterTab {
        ALL,
        VIDEOS,
        MUSIC
    }

    private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "webm", "mov", "avi", "m4v", "3gp", "ts")
    private val AUDIO_EXTENSIONS = setOf("m4a", "mp3", "opus", "flac", "ogg", "wav", "aac", "wma", "alac")

    fun classify(item: HistoryItem): FilterTab {
        val primaryPath = item.downloadPath.firstOrNull().orEmpty()
        val ext = primaryPath.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext in AUDIO_EXTENSIONS) return FilterTab.MUSIC
        if (ext in VIDEO_EXTENSIONS) return FilterTab.VIDEOS

        return when (item.type) {
            DownloadType.audio -> FilterTab.MUSIC
            DownloadType.video -> FilterTab.VIDEOS
            else -> {
                val formatExt = item.format.container.lowercase(Locale.US)
                if (formatExt in AUDIO_EXTENSIONS) FilterTab.MUSIC else FilterTab.VIDEOS
            }
        }
    }

    fun filter(
        items: List<HistoryItem>,
        tab: FilterTab,
        query: String? = null
    ): List<HistoryItem> {
        val trimmedQuery = query?.trim().orEmpty().lowercase(Locale.US)
        return items.filter { item ->
            val tabMatches = when (tab) {
                FilterTab.ALL -> true
                FilterTab.VIDEOS -> classify(item) == FilterTab.VIDEOS
                FilterTab.MUSIC -> classify(item) == FilterTab.MUSIC
            }
            if (!tabMatches) return@filter false
            if (trimmedQuery.isEmpty()) return@filter true

            item.title.lowercase(Locale.US).contains(trimmedQuery) ||
                item.author.lowercase(Locale.US).contains(trimmedQuery)
        }
    }
}
