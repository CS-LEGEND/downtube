package com.deniscerri.ytdl.util.simple

import com.deniscerri.ytdl.database.enums.DownloadType
import com.deniscerri.ytdl.database.models.Format
import kotlin.math.abs

/**
 * Grouped, simplified download options ready for Milestone 3's SnapTube-style bottom sheet.
 */
data class SimpleQualityCatalog(
    val audioOptions: List<SimpleQualityOption>,
    val videoOptions: List<SimpleQualityOption>,
    val recommendedOptionId: String?
)

/**
 * A single user-facing download option in the simplified quality picker.
 */
data class SimpleQualityOption(
    val id: String,
    val type: DownloadType,
    val label: String,
    val badge: String?,
    val container: String,
    val height: Int?,
    val audioBitrateKbps: Int?,
    val estimatedBytes: Long,
    val primaryFormat: Format,
    val pairedAudioFormat: Format?,
    val requiresTranscode: Boolean,
    val isLastUsed: Boolean
)

/**
 * Pure-Kotlin mapper that collapses raw yt-dlp / NewPipe [Format] lists into clean,
 * deduplicated SnapTube-style Music and Video tiers with combined DASH file-size estimation
 * and sticky last-used highlighting.
 */
object SimpleQualityMapper {

    private val STANDARD_VIDEO_TIERS = listOf(240, 360, 480, 720, 1080, 1440, 2160)

    const val OPTION_ID_AUDIO_M4A_FAST = "audio_m4a_fast"
    const val OPTION_ID_AUDIO_MP3_128K = "audio_mp3_128k"
    const val OPTION_ID_AUDIO_MP3_320K = "audio_mp3_320k"

    /**
     * Maps raw [formats] into a deduplicated [SimpleQualityCatalog].
     *
     * @param formats Raw video and audio formats from NewPipe or yt-dlp.
     * @param durationSeconds Media duration in seconds, used as a bitrate fallback when `filesize == 0`.
     * @param sticky Optional last-used preference to flag [SimpleQualityOption.isLastUsed] and set [SimpleQualityCatalog.recommendedOptionId].
     */
    fun map(
        formats: List<Format>,
        durationSeconds: Long = 0L,
        sticky: StickyQualityPreference? = null
    ): SimpleQualityCatalog {
        if (formats.isEmpty()) {
            return SimpleQualityCatalog(emptyList(), emptyList(), recommendedOptionId = null)
        }

        val rawAudioOptions = buildAudioOptions(formats, durationSeconds)
        val rawVideoOptions = buildVideoOptions(formats, durationSeconds)

        val matchedStickyId = resolveStickyOptionId(sticky, rawAudioOptions, rawVideoOptions)
        val recommendedId = matchedStickyId ?: pickDefaultRecommendedId(rawVideoOptions, rawAudioOptions)

        val audioOptions = rawAudioOptions.map { option ->
            option.copy(isLastUsed = matchedStickyId != null && option.id == matchedStickyId)
        }
        val videoOptions = rawVideoOptions.map { option ->
            option.copy(isLastUsed = matchedStickyId != null && option.id == matchedStickyId)
        }

        return SimpleQualityCatalog(
            audioOptions = audioOptions,
            videoOptions = videoOptions,
            recommendedOptionId = recommendedId
        )
    }

    /**
     * Estimates a format's byte size using [Format.filesize] when available, falling back to
     * `(tbr_kbps * 1000 / 8) * durationSeconds` when `filesize <= 0`.
     */
    fun estimateFormatBytes(format: Format, durationSeconds: Long): Long {
        if (format.filesize > 0L) return format.filesize
        if (durationSeconds <= 0L) return 0L
        val tbrKbps = StickyFormatResolver.parseTbrKbpsDouble(format.tbr) ?: return 0L
        return ((tbrKbps * 1000.0 / 8.0) * durationSeconds).toLong().coerceAtLeast(0L)
    }

    private fun buildVideoOptions(formats: List<Format>, durationSeconds: Long): List<SimpleQualityOption> {
        val videoFormats = formats.filter(StickyFormatResolver::isVideoFormat)
        if (videoFormats.isEmpty()) return emptyList()

        val groupedByTier = linkedMapOf<Int, MutableList<Format>>()
        for (format in videoFormats) {
            val rawHeight = StickyFormatResolver.extractVideoHeight(format) ?: continue
            val tier = mapToStandardTier(rawHeight) ?: continue
            groupedByTier.getOrPut(tier) { mutableListOf() }.add(format)
        }

        if (groupedByTier.isEmpty()) return emptyList()

        val bestM4aAudio = StickyFormatResolver.resolveBestPairedAudio(formats, preferM4aForFastRemux = true)
        val bestAnyAudio = StickyFormatResolver.resolveBestPairedAudio(formats, preferM4aForFastRemux = false)

        return groupedByTier.keys.sorted().map { tier ->
            val candidates = groupedByTier.getValue(tier)
            val bestVideo = candidates.maxWith(
                compareBy<Format>(
                    { StickyFormatResolver.videoCodecPriority(it) },
                    { StickyFormatResolver.parseTbrKbpsDouble(it.tbr) ?: 0.0 },
                    { it.filesize }
                )
            )

            val isVideoOnly = StickyFormatResolver.isVideoOnlyFormat(bestVideo)
            val isFastMp4Video = StickyFormatResolver.videoCodecPriority(bestVideo) >= 35 ||
                StickyFormatResolver.matchesVideoContainer(bestVideo, "mp4")
            val pairedAudio = if (isVideoOnly) {
                if (isFastMp4Video) (bestM4aAudio ?: bestAnyAudio) else (bestAnyAudio ?: bestM4aAudio)
            } else {
                null
            }

            val videoBytes = estimateFormatBytes(bestVideo, durationSeconds)
            val audioBytes = pairedAudio?.let { estimateFormatBytes(it, durationSeconds) } ?: 0L
            val combinedBytes = videoBytes + audioBytes

            val container = if (isFastMp4Video) {
                "mp4"
            } else {
                bestVideo.container.trim().lowercase().ifBlank { "mp4" }
            }

            SimpleQualityOption(
                id = videoOptionId(tier),
                type = DownloadType.video,
                label = "${tier}p",
                badge = videoTierBadge(tier),
                container = container,
                height = tier,
                audioBitrateKbps = pairedAudio?.let { StickyFormatResolver.extractAudioBitrateKbps(it) },
                estimatedBytes = combinedBytes,
                primaryFormat = bestVideo,
                pairedAudioFormat = pairedAudio,
                requiresTranscode = false,
                isLastUsed = false
            )
        }
    }

    private fun buildAudioOptions(formats: List<Format>, durationSeconds: Long): List<SimpleQualityOption> {
        val audioFormats = formats.filter(StickyFormatResolver::isAudioOnlyFormat)
        if (audioFormats.isEmpty()) return emptyList()

        val m4aFormat = StickyFormatResolver.resolveBestPairedAudio(audioFormats, preferM4aForFastRemux = true)
            ?: audioFormats.first()
        val m4aBitrate = StickyFormatResolver.extractAudioBitrateKbps(m4aFormat)
        val m4aBytes = estimateFormatBytes(m4aFormat, durationSeconds)

        val mp3128Source = StickyFormatResolver.resolveAudioFormat(
            audioFormats,
            StickyQualityPreference(DownloadType.audio, audioBitrateKbps = 128, container = "mp3")
        ) ?: m4aFormat
        val mp3128Bytes = if (durationSeconds > 0L) {
            ((128.0 * 1000.0 / 8.0) * durationSeconds).toLong()
        } else {
            estimateFormatBytes(mp3128Source, durationSeconds)
        }

        val mp3320Source = StickyFormatResolver.resolveAudioFormat(
            audioFormats,
            StickyQualityPreference(DownloadType.audio, audioBitrateKbps = 320, container = "mp3")
        ) ?: audioFormats.maxByOrNull { StickyFormatResolver.extractAudioBitrateKbps(it) ?: 0 } ?: m4aFormat
        val mp3320Bytes = if (durationSeconds > 0L) {
            ((320.0 * 1000.0 / 8.0) * durationSeconds).toLong()
        } else {
            estimateFormatBytes(mp3320Source, durationSeconds)
        }

        return listOf(
            SimpleQualityOption(
                id = OPTION_ID_AUDIO_M4A_FAST,
                type = DownloadType.audio,
                label = "M4A Fast",
                badge = "Fast",
                container = "m4a",
                height = null,
                audioBitrateKbps = m4aBitrate,
                estimatedBytes = m4aBytes,
                primaryFormat = m4aFormat,
                pairedAudioFormat = null,
                requiresTranscode = false,
                isLastUsed = false
            ),
            SimpleQualityOption(
                id = OPTION_ID_AUDIO_MP3_128K,
                type = DownloadType.audio,
                label = "MP3 128K",
                badge = null,
                container = "mp3",
                height = null,
                audioBitrateKbps = 128,
                estimatedBytes = mp3128Bytes,
                primaryFormat = mp3128Source,
                pairedAudioFormat = null,
                requiresTranscode = true,
                isLastUsed = false
            ),
            SimpleQualityOption(
                id = OPTION_ID_AUDIO_MP3_320K,
                type = DownloadType.audio,
                label = "MP3 320K",
                badge = "HQ",
                container = "mp3",
                height = null,
                audioBitrateKbps = 320,
                estimatedBytes = mp3320Bytes,
                primaryFormat = mp3320Source,
                pairedAudioFormat = null,
                requiresTranscode = true,
                isLastUsed = false
            )
        )
    }

    private fun resolveStickyOptionId(
        sticky: StickyQualityPreference?,
        audioOptions: List<SimpleQualityOption>,
        videoOptions: List<SimpleQualityOption>
    ): String? {
        if (sticky == null) return null
        return when (sticky.downloadType) {
            DownloadType.video -> {
                if (videoOptions.isEmpty()) return null
                val targetHeight = sticky.videoHeight?.takeIf { it > 0 } ?: return null
                val exact = videoOptions.firstOrNull { it.height == targetHeight }
                if (exact != null) return exact.id

                val closestLower = videoOptions.filter { (it.height ?: 0) <= targetHeight }.maxByOrNull { it.height ?: 0 }
                if (closestLower != null) return closestLower.id

                val closestHigher = videoOptions.filter { (it.height ?: Int.MAX_VALUE) >= targetHeight }.minByOrNull { it.height ?: Int.MAX_VALUE }
                closestHigher?.id
            }
            DownloadType.audio -> {
                if (audioOptions.isEmpty()) return null
                val container = sticky.container.trim().lowercase()
                if (container == "mp3") {
                    val targetBitrate = sticky.audioBitrateKbps ?: 128
                    val mp3Options = audioOptions.filter { it.container == "mp3" }
                    mp3Options.minByOrNull { abs((it.audioBitrateKbps ?: 128) - targetBitrate) }?.id
                } else {
                    audioOptions.firstOrNull { it.id == OPTION_ID_AUDIO_M4A_FAST }?.id
                        ?: audioOptions.first().id
                }
            }
            else -> null
        }
    }

    private fun pickDefaultRecommendedId(
        videoOptions: List<SimpleQualityOption>,
        audioOptions: List<SimpleQualityOption>
    ): String? {
        if (videoOptions.isNotEmpty()) {
            return videoOptions.firstOrNull { it.height == 720 }?.id
                ?: videoOptions.firstOrNull { it.height == 1080 }?.id
                ?: videoOptions.filter { (it.height ?: 0) <= 1080 }.maxByOrNull { it.height ?: 0 }?.id
                ?: videoOptions.first().id
        }
        return audioOptions.firstOrNull()?.id
    }

    private fun mapToStandardTier(height: Int): Int? {
        if (height < 200) return null
        val exact = STANDARD_VIDEO_TIERS.firstOrNull { it == height }
        if (exact != null) return exact
        val nearest = STANDARD_VIDEO_TIERS.minByOrNull { abs(it - height) } ?: return height
        // Snap near-standard heights (e.g., 1088p -> 1080p, 718p -> 720p, 540p -> 480p) within 15%,
        // otherwise preserve the stream's short-edge tier so valid qualities are never silently dropped.
        return if (abs(nearest - height) <= (nearest * 0.15)) nearest else height
    }

    private fun videoTierBadge(tier: Int): String? = when (tier) {
        720 -> "HD"
        1080 -> "Full HD"
        1440 -> "2K"
        2160 -> "4K"
        else -> null
    }

    fun videoOptionId(tier: Int): String = "video_${tier}p"
}
