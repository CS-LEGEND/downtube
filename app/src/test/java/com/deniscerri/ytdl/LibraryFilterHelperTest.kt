package com.deniscerri.ytdl

import com.deniscerri.ytdl.database.enums.DownloadType
import com.deniscerri.ytdl.database.models.Format
import com.deniscerri.ytdl.database.models.HistoryItem
import com.deniscerri.ytdl.util.simple.LibraryFilterHelper
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryFilterHelperTest {

    private fun item(
        id: Long,
        title: String,
        author: String,
        type: DownloadType,
        path: String
    ): HistoryItem = HistoryItem(
        id = id,
        url = "https://youtu.be/$id",
        title = title,
        author = author,
        duration = "3:20",
        thumb = "",
        type = type,
        time = 1_700_000_000L + id,
        downloadPath = listOf(path),
        website = "YouTube",
        format = Format(),
        filesize = 1024L,
        downloadId = id
    )

    @Test
    fun filtersByAllVideosAndMusicTabs() {
        val list = listOf(
            item(1, "4K Travel Vlog", "Alex", DownloadType.video, "/storage/DownTube/vlog.mp4"),
            item(2, "Chill Lofi Mix", "BeatsCo", DownloadType.audio, "/storage/DownTube/lofi.m4a"),
            item(3, "Podcast Episode", "Studio", DownloadType.video, "/storage/DownTube/pod.mp3")
        )

        assertEquals(3, LibraryFilterHelper.filter(list, LibraryFilterHelper.FilterTab.ALL).size)

        val videos = LibraryFilterHelper.filter(list, LibraryFilterHelper.FilterTab.VIDEOS)
        assertEquals(listOf(1L), videos.map { it.id })

        val music = LibraryFilterHelper.filter(list, LibraryFilterHelper.FilterTab.MUSIC)
        assertEquals(listOf(2L, 3L), music.map { it.id })
    }

    @Test
    fun filtersCaseInsensitivelyByTitleOrAuthor() {
        val list = listOf(
            item(1, "Kotlin Coroutines Guide", "JetBrains", DownloadType.video, "/storage/a.mp4"),
            item(2, "Ambient Piano", "Mozart", DownloadType.audio, "/storage/b.m4a")
        )

        val byTitle = LibraryFilterHelper.filter(list, LibraryFilterHelper.FilterTab.ALL, "coroutines")
        assertEquals(listOf(1L), byTitle.map { it.id })

        val byAuthor = LibraryFilterHelper.filter(list, LibraryFilterHelper.FilterTab.MUSIC, "MOZART")
        assertEquals(listOf(2L), byAuthor.map { it.id })
    }
}
