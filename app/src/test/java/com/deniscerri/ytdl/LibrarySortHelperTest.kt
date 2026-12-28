package com.deniscerri.ytdl

import com.deniscerri.ytdl.database.enums.DownloadType
import com.deniscerri.ytdl.database.models.Format
import com.deniscerri.ytdl.database.models.HistoryItem
import com.deniscerri.ytdl.util.simple.LibrarySortHelper
import com.deniscerri.ytdl.util.simple.LibrarySortOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class LibrarySortHelperTest {

    private fun sampleItem(
        id: Long,
        title: String,
        time: Long,
        filesize: Long
    ) = HistoryItem(
        id = id,
        url = "https://youtu.be/$id",
        title = title,
        author = "Creator",
        duration = "03:20",
        thumb = "",
        type = DownloadType.video,
        time = time,
        downloadPath = listOf("/storage/emulated/0/Download/$id.mp4"),
        website = "youtube",
        format = Format(),
        filesize = filesize,
        downloadId = id
    )

    @Test
    fun sortsByNewestNameAndSizeDeterministically() {
        val items = listOf(
            sampleItem(1, "Zebra Clip", time = 1_700_000_100L, filesize = 50_000_000L),
            sampleItem(2, "alpha Song", time = 1_700_000_300L, filesize = 10_000_000L),
            sampleItem(3, "Beta Talk", time = 1_700_000_200L, filesize = 90_000_000L)
        )

        val newest = LibrarySortHelper.sortItems(items, LibrarySortOrder.NEWEST)
        assertEquals(listOf(2L, 3L, 1L), newest.map { it.id })

        val byName = LibrarySortHelper.sortItems(items, LibrarySortOrder.NAME)
        assertEquals(listOf(2L, 3L, 1L), byName.map { it.id })

        val bySize = LibrarySortHelper.sortItems(items, LibrarySortOrder.SIZE)
        assertEquals(listOf(3L, 1L, 2L), bySize.map { it.id })
    }

    @Test
    fun summarizesLibraryCountAndTotalBytesWithResolvedOverrides() {
        val items = listOf(
            sampleItem(1, "A", time = 100L, filesize = 100L * 1024L * 1024L),
            sampleItem(2, "B", time = 200L, filesize = 0L)
        )
        val resolved = mapOf(2L to 250L * 1024L * 1024L)
        val summary = LibrarySortHelper.summarizeLibrary(items, resolved)

        assertEquals(2, summary.fileCount)
        assertEquals(350L * 1024L * 1024L, summary.totalBytes)
        assertEquals("350 MB", summary.formattedTotalSize)
    }

    @Test
    fun formatsBytesAcrossUnitsCleanly() {
        assertEquals("0 MB", LibrarySortHelper.formatBytes(0L))
        assertEquals("512 KB", LibrarySortHelper.formatBytes(512L * 1024L))
        assertEquals("14.5 MB", LibrarySortHelper.formatBytes((14.5 * 1024 * 1024).toLong()))
        assertEquals("420 MB", LibrarySortHelper.formatBytes(420L * 1024L * 1024L))
        assertEquals("1.5 GB", LibrarySortHelper.formatBytes((1.5 * 1024 * 1024 * 1024).toLong()))
    }
}
