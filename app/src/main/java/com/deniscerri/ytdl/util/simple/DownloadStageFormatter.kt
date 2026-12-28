package com.deniscerri.ytdl.util.simple

import java.util.Locale

/**
 * Translates raw yt-dlp / FFmpeg progress and status strings into clean, human-readable
 * 3-stage labels (Preparing… -> Downloading (speed • ETA) -> Saving file…) for Simple Mode.
 */
object DownloadStageFormatter {

    enum class Stage {
        PREPARING,
        DOWNLOADING,
        SAVING,
        PAUSED,
        QUEUED,
        FAILED,
        DONE
    }

    data class DownloadStageUi(
        val stage: Stage,
        val label: String
    )

    private val POST_PROCESSING_MARKERS = listOf(
        "[ffmpeg]",
        "[merger]",
        "[extractaudio]",
        "[fixup",
        "[embedthumbnail]",
        "[metadata]",
        "merging formats",
        "converting",
        "post-processing",
        "destination:"
    )

    private val SPEED_REGEX = Regex("""at\s+([0-9]+(?:\.[0-9]+)?\s*[KMGTP]?i?B/s)""", RegexOption.IGNORE_CASE)
    private val ETA_REGEX = Regex("""ETA\s+([0-9]{1,2}:[0-9]{2}(?::[0-9]{2})?)""", RegexOption.IGNORE_CASE)
    private val PERCENT_REGEX = Regex("""([0-9]{1,3}(?:\.[0-9]+)?)%""")

    fun format(
        status: String?,
        progress: Int,
        rawOutput: String?
    ): DownloadStageUi {
        val normalizedStatus = status?.trim()?.lowercase(Locale.US).orEmpty()
        val output = rawOutput.orEmpty()
        val lowerOutput = output.lowercase(Locale.US)

        when {
            normalizedStatus.contains("pause") ->
                return DownloadStageUi(Stage.PAUSED, "Paused")
            normalizedStatus.contains("queue") || normalizedStatus.contains("schedul") ->
                return DownloadStageUi(Stage.QUEUED, "Queued")
            normalizedStatus.contains("error") || normalizedStatus.contains("fail") ->
                return DownloadStageUi(Stage.FAILED, "Download failed")
            normalizedStatus.contains("done") || normalizedStatus.contains("complete") ->
                return DownloadStageUi(Stage.DONE, "Saved")
        }

        val isPostProcessing = POST_PROCESSING_MARKERS.any { lowerOutput.contains(it) }
        if (isPostProcessing && (progress >= 95 || !lowerOutput.contains("[download]"))) {
            return DownloadStageUi(Stage.SAVING, "Saving file…")
        }
        if (progress >= 99 && (isPostProcessing || lowerOutput.contains("100%"))) {
            return DownloadStageUi(Stage.SAVING, "Saving file…")
        }

        val effectivePercent = when {
            progress in 1..100 -> progress
            else -> PERCENT_REGEX.find(output)?.groupValues?.getOrNull(1)
                ?.toDoubleOrNull()?.toInt()?.coerceIn(0, 100) ?: 0
        }

        if (effectivePercent <= 0) {
            return DownloadStageUi(Stage.PREPARING, "Preparing…")
        }

        val speed = SPEED_REGEX.find(output)?.groupValues?.getOrNull(1)?.replace(" ", "")
        val eta = ETA_REGEX.find(output)?.groupValues?.getOrNull(1)

        val parts = mutableListOf("Downloading • $effectivePercent%")
        if (!speed.isNullOrBlank()) parts.add(speed)
        if (!eta.isNullOrBlank() && eta != "00:00") parts.add("ETA $eta")

        return DownloadStageUi(
            stage = Stage.DOWNLOADING,
            label = parts.joinToString(" • ")
        )
    }
}
