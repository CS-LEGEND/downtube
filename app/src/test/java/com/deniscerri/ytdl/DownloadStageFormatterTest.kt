package com.deniscerri.ytdl

import com.deniscerri.ytdl.util.simple.DownloadStageFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadStageFormatterTest {

    @Test
    fun mapsZeroPercentActiveToPreparing() {
        val ui = DownloadStageFormatter.format(
            status = "Active",
            progress = 0,
            rawOutput = "[youtube] Extracting URL..."
        )
        assertEquals(DownloadStageFormatter.Stage.PREPARING, ui.stage)
        assertEquals("Preparing…", ui.label)
    }

    @Test
    fun mapsActiveDownloadWithSpeedAndEtaCleanly() {
        val ui = DownloadStageFormatter.format(
            status = "Active",
            progress = 42,
            rawOutput = "[download]  42.3% of   54.12MiB at    3.45MiB/s ETA 00:09"
        )
        assertEquals(DownloadStageFormatter.Stage.DOWNLOADING, ui.stage)
        assertEquals("Downloading • 42% • 3.45MiB/s • ETA 00:09", ui.label)
    }

    @Test
    fun mapsPostProcessingAndMergerLinesToSavingFile() {
        val mergerUi = DownloadStageFormatter.format(
            status = "Active",
            progress = 99,
            rawOutput = "[Merger] Merging formats into \"video.mp4\""
        )
        assertEquals(DownloadStageFormatter.Stage.SAVING, mergerUi.stage)
        assertEquals("Saving file…", mergerUi.label)

        val ffmpegUi = DownloadStageFormatter.format(
            status = "Active",
            progress = 100,
            rawOutput = "[ExtractAudio] Destination: track.m4a"
        )
        assertEquals(DownloadStageFormatter.Stage.SAVING, ffmpegUi.stage)
        assertEquals("Saving file…", ffmpegUi.label)
    }

    @Test
    fun mapsPausedQueuedAndFailedStatuses() {
        assertEquals(
            DownloadStageFormatter.Stage.PAUSED,
            DownloadStageFormatter.format("ActivePaused", 50, "").stage
        )
        assertEquals(
            DownloadStageFormatter.Stage.QUEUED,
            DownloadStageFormatter.format("Queued", 0, "").stage
        )
        val failed = DownloadStageFormatter.format("Error", 0, "HTTP 403")
        assertEquals(DownloadStageFormatter.Stage.FAILED, failed.stage)
        assertTrue(failed.label.isNotBlank())
    }
}
