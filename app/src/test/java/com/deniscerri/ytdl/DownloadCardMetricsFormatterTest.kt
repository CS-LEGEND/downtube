package com.deniscerri.ytdl

import com.deniscerri.ytdl.util.simple.DownloadCardMetricsFormatter
import com.deniscerri.ytdl.util.simple.DownloadStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadCardMetricsFormatterTest {

    @Test
    fun parsesStandardYtDlpDownloadLineCleanly() {
        val raw = "[download]  64.2% of ~48.6MiB at  4.25MiB/s ETA 00:18 (frag 5/12)"
        val summary = DownloadCardMetricsFormatter.parseProgressLine(raw, progressPercent = 64)

        assertEquals(DownloadStage.DOWNLOADING, summary.stage)
        assertEquals(64, summary.percent)
        assertEquals("4.25 MB/s", summary.speedText)
        assertEquals("18s", summary.etaText)
        assertEquals("48.6MB", summary.sizeText)
        assertEquals("64% • 4.25 MB/s • 18s", summary.compactLine)
        assertFalse(summary.compactLine.contains("[download]"))
        assertFalse(summary.compactLine.contains("frag"))
    }

    @Test
    fun detectsSavingStageForMergerAndPostProcessing() {
        val merger = DownloadCardMetricsFormatter.parseProgressLine(
            "[Merger] Merging formats into \"video.mp4\"",
            progressPercent = 100
        )
        assertEquals(DownloadStage.SAVING, merger.stage)
        assertEquals("100%", merger.compactLine)

        val audio = DownloadCardMetricsFormatter.parseProgressLine(
            "[ExtractAudio] Destination: song.mp3",
            progressPercent = 99
        )
        assertEquals(DownloadStage.SAVING, audio.stage)
    }

    @Test
    fun detectsPreparingStageWhenNoProgressYet() {
        val summary = DownloadCardMetricsFormatter.parseProgressLine(
            "[youtube] Extracting URL: https://youtu.be/abc",
            progressPercent = 0
        )
        assertEquals(DownloadStage.PREPARING, summary.stage)
        assertTrue(summary.compactLine.isEmpty())
    }

    @Test
    fun detectsPausedStageAndPreservesPercentAndSize() {
        val summary = DownloadCardMetricsFormatter.parseProgressLine(
            "[download] 42.0% of 120.5MiB at 0B/s",
            progressPercent = 42,
            isPaused = true
        )
        assertEquals(DownloadStage.PAUSED, summary.stage)
        assertEquals("42% • 120.5MB", summary.compactLine)
    }
}
