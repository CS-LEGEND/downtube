package com.deniscerri.ytdl.util.simple

import java.util.Locale

enum class DownloadStage {
    PREPARING,
    DOWNLOADING,
    SAVING,
    PAUSED
}

data class DownloadMetricsSummary(
    val stage: DownloadStage,
    val percent: Int?,
    val speedText: String?,
    val etaText: String?,
    val sizeText: String?,
    val compactLine: String
)

/**
 * Parses noisy yt-dlp / aria2 progress output lines into clean, consumer-friendly stage pills
 * and a concise single-line metrics summary for Simple Mode active download cards.
 */
object DownloadCardMetricsFormatter {

    private val PERCENT_REGEX = Regex("""(\d{1,3}(?:\.\d+)?)\s*%""")
    private val SPEED_REGEX = Regex("""(\d+(?:\.\d+)?)\s*([KMG]?i?B/s)""", RegexOption.IGNORE_CASE)
    private val SIZE_REGEX = Regex("""(?:of\s+~?\s*)(\d+(?:\.\d+)?\s*[KMG]?i?B)\b""", RegexOption.IGNORE_CASE)
    private val ETA_REGEX = Regex("""ETA\s+(\d{1,2}:\d{2}(?::\d{2})?)""", RegexOption.IGNORE_CASE)

    private val SAVING_MARKERS = listOf(
        "[merger]",
        "[fixup",
        "[extractaudio]",
        "[metadata]",
        "[embedthumbnail]",
        "[ffmpeg",
        "merging formats",
        "post-processing",
        "postprocessing",
        "deleting original file",
        "converting",
        "moving file",
        "saving"
    )

    fun parseProgressLine(
        rawLine: String?,
        progressPercent: Int = 0,
        isPaused: Boolean = false
    ): DownloadMetricsSummary {
        val line = rawLine?.trim().orEmpty()
        val lower = line.lowercase(Locale.US)

        val parsedPercent = PERCENT_REGEX.find(line)?.groupValues?.getOrNull(1)
            ?.toDoubleOrNull()?.toInt()?.coerceIn(0, 100)
        val effectivePercent = when {
            progressPercent in 1..100 -> progressPercent
            parsedPercent != null -> parsedPercent
            progressPercent == 0 && parsedPercent == 0 -> 0
            else -> null
        }

        val speedMatch = SPEED_REGEX.find(line)
        val speedText = speedMatch?.let { normalizeUnit("${it.groupValues[1]} ${it.groupValues[2]}") }

        val sizeMatch = SIZE_REGEX.find(line)
        val sizeText = sizeMatch?.let { normalizeUnit(it.groupValues[1]) }

        val etaMatch = ETA_REGEX.find(line)
        val etaText = etaMatch?.groupValues?.getOrNull(1)?.let { formatEta(it) }

        val isSavingMarker = SAVING_MARKERS.any { lower.contains(it) }
        val stage = when {
            isPaused -> DownloadStage.PAUSED
            isSavingMarker || (effectivePercent != null && effectivePercent >= 100) -> DownloadStage.SAVING
            (effectivePercent != null && effectivePercent > 0) || speedText != null || lower.contains("[download]") && parsedPercent != null ->
                DownloadStage.DOWNLOADING
            else -> DownloadStage.PREPARING
        }

        val parts = mutableListOf<String>()
        if (effectivePercent != null && stage != DownloadStage.PREPARING) {
            parts.add("$effectivePercent%")
        }
        if (stage == DownloadStage.DOWNLOADING) {
            if (!speedText.isNullOrBlank()) parts.add(speedText)
            if (!etaText.isNullOrBlank()) {
                parts.add(etaText)
            } else if (!sizeText.isNullOrBlank()) {
                parts.add(sizeText)
            }
        } else if (stage == DownloadStage.PAUSED && !sizeText.isNullOrBlank()) {
            parts.add(sizeText)
        }

        return DownloadMetricsSummary(
            stage = stage,
            percent = effectivePercent,
            speedText = speedText,
            etaText = etaText,
            sizeText = sizeText,
            compactLine = parts.joinToString(" • ")
        )
    }

    private fun normalizeUnit(raw: String): String {
        return raw.trim()
            .replace(Regex("""\s+"""), " ")
            .replace("KiB", "KB", ignoreCase = true)
            .replace("MiB", "MB", ignoreCase = true)
            .replace("GiB", "GB", ignoreCase = true)
    }

    private fun formatEta(clock: String): String? {
        val segments = clock.split(":").mapNotNull { it.toIntOrNull() }
        val totalSeconds = when (segments.size) {
            2 -> segments[0] * 60 + segments[1]
            3 -> segments[0] * 3600 + segments[1] * 60 + segments[2]
            else -> return null
        }
        if (totalSeconds <= 0) return null
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return when {
            hours > 0 -> "${hours}h ${minutes}m"
            minutes > 0 -> if (seconds > 0) "${minutes}m ${seconds}s" else "${minutes}m"
            else -> "${seconds}s"
        }
    }
}
