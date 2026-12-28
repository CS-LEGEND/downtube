package com.deniscerri.ytdl.util.simple

import com.deniscerri.ytdl.database.models.HistoryItem
import java.util.Locale

enum class LibrarySortOrder {
    NEWEST,
    NAME,
    SIZE
}

data class LibrarySummary(
    val fileCount: Int,
    val totalBytes: Long,
    val formattedTotalSize: String
)

/**
 * Pure-Kotlin sorting and storage summary helpers for the My Files consumer media library.
 */
object LibrarySortHelper {

    fun sortItems(
        items: List<HistoryItem>,
        order: LibrarySortOrder,
        resolvedSizes: Map<Long, Long> = emptyMap()
    ): List<HistoryItem> {
        return when (order) {
            LibrarySortOrder.NEWEST -> items.sortedWith(
                compareByDescending<HistoryItem> { normalizeTimestampMillis(it.time) }
                    .thenByDescending { it.id }
            )
            LibrarySortOrder.NAME -> items.sortedWith(
                compareBy<HistoryItem> { it.title.trim().lowercase(Locale.US) }
                    .thenByDescending { it.id }
            )
            LibrarySortOrder.SIZE -> items.sortedWith(
                compareByDescending<HistoryItem> { effectiveSize(it, resolvedSizes) }
                    .thenByDescending { normalizeTimestampMillis(it.time) }
                    .thenByDescending { it.id }
            )
        }
    }

    fun summarizeLibrary(
        items: List<HistoryItem>,
        resolvedSizes: Map<Long, Long> = emptyMap()
    ): LibrarySummary {
        var total = 0L
        for (item in items) {
            total += effectiveSize(item, resolvedSizes)
        }
        return LibrarySummary(
            fileCount = items.size,
            totalBytes = total,
            formattedTotalSize = formatBytes(total)
        )
    }

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        if (safe == 0L) return "0 MB"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            safe >= gb -> String.format(Locale.US, "%.1f GB", safe / gb)
            safe >= mb -> {
                val valMb = safe / mb
                if (valMb >= 100.0) String.format(Locale.US, "%.0f MB", valMb)
                else String.format(Locale.US, "%.1f MB", valMb)
            }
            safe >= kb -> String.format(Locale.US, "%.0f KB", safe / kb)
            else -> "$safe B"
        }
    }

    private fun effectiveSize(item: HistoryItem, resolvedSizes: Map<Long, Long>): Long {
        val override = resolvedSizes[item.id]
        if (override != null && override > 0L) return override
        return item.filesize.coerceAtLeast(0L)
    }

    private fun normalizeTimestampMillis(rawTime: Long): Long {
        if (rawTime <= 0L) return 0L
        return if (rawTime < 10_000_000_000L) rawTime * 1000L else rawTime
    }
}
