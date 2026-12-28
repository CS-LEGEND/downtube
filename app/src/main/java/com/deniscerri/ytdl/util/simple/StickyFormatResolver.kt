package com.deniscerri.ytdl.util.simple

import com.deniscerri.ytdl.database.models.Format
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure-Kotlin format matching engine for resolving the closest compatible video or audio
 * [Format] against a saved [StickyQualityPreference].
 *
 * Intentionally free of Android framework dependencies so it runs fast and is 100% JVM unit-testable.
 */
object StickyFormatResolver {

    private val HEIGHT_P_REGEX = Regex("""(\d{3,4})\s*p""", RegexOption.IGNORE_CASE)
    private val DIMENSION_REGEX = Regex("""(\d{2,4})\s*[xX×]\s*(\d{2,4})""")
    private val BITRATE_REGEX = Regex("""(\d+(?:\.\d+)?)\s*k(?:bps)?""", RegexOption.IGNORE_CASE)
    private val PURE_NUMBER_REGEX = Regex("""^(\d+(?:\.\d+)?)$""")

    private val AUDIO_CONTAINERS = setOf("m4a", "mp3", "aac", "opus", "ogg", "oga", "wav", "flac", "alac", "vorbis", "webm")

    /**
     * Resolves the best matching video [Format] for [sticky]:
     * 1. Exact height match (preferring fast-remux MP4 / H.264 / matching container)
     * 2. Closest lower height (highest available height <= target)
     * 3. Closest higher height (lowest available height >= target)
     * 4. Fallback to best fast-remux video if no height metadata is parseable
     *
     * Returns `null` if [sticky] is `null`, has no target height, or [formats] contains no video streams.
     */
    fun resolveVideoFormat(formats: List<Format>, sticky: StickyQualityPreference?): Format? {
        val targetHeight = sticky?.videoHeight?.takeIf { it > 0 } ?: return null
        val videoFormats = formats.filter(::isVideoFormat)
        if (videoFormats.isEmpty()) return null

        val preferredContainer = sticky.container.trim().lowercase()
        val withHeights = videoFormats.map { it to extractVideoHeight(it) }
        val knownHeights = withHeights.filter { it.second != null }

        if (knownHeights.isEmpty()) {
            return videoFormats.maxWithOrNull(videoFastRemuxComparator(preferredContainer))
        }

        val exactMatches = knownHeights.filter { it.second == targetHeight }.map { it.first }
        if (exactMatches.isNotEmpty()) {
            return exactMatches.maxWithOrNull(videoFastRemuxComparator(preferredContainer))
        }

        val lowerMaxHeight = knownHeights.mapNotNull { it.second }.filter { it <= targetHeight }.maxOrNull()
        if (lowerMaxHeight != null) {
            return knownHeights
                .filter { it.second == lowerMaxHeight }
                .map { it.first }
                .maxWithOrNull(videoFastRemuxComparator(preferredContainer))
        }

        val higherMinHeight = knownHeights.mapNotNull { it.second }.filter { it >= targetHeight }.minOrNull()
        if (higherMinHeight != null) {
            return knownHeights
                .filter { it.second == higherMinHeight }
                .map { it.first }
                .maxWithOrNull(videoFastRemuxComparator(preferredContainer))
        }

        return videoFormats.maxWithOrNull(videoFastRemuxComparator(preferredContainer))
    }

    /**
     * Resolves the best matching audio-only [Format] for [sticky]:
     * - Prefers matching native container when available (e.g. `m4a` / `mp4a`, `webm` / `opus`).
     * - When [sticky.container] is `mp3` (a transcode target not served natively by YouTube),
     *   picks the highest-fidelity native audio stream closest to [sticky.audioBitrateKbps].
     * - Picks closest bitrate to [sticky.audioBitrateKbps], breaking ties by preferring >= target bitrate,
     *   higher bitrate, and larger filesize.
     */
    fun resolveAudioFormat(formats: List<Format>, sticky: StickyQualityPreference?): Format? {
        if (sticky == null) return null
        val audioFormats = formats.filter(::isAudioOnlyFormat).ifEmpty {
            formats.filter { it.vcodec.isBlank() || it.vcodec.equals("none", ignoreCase = true) }
        }
        if (audioFormats.isEmpty()) return null

        val targetContainer = sticky.container.trim().lowercase()
        val targetBitrate = sticky.audioBitrateKbps?.takeIf { it > 0 }

        val containerMatched = if (targetContainer.isNotBlank() && targetContainer != "mp3") {
            audioFormats.filter { matchesAudioContainer(it, targetContainer) }
        } else {
            emptyList()
        }
        val pool = containerMatched.ifEmpty { audioFormats }

        if (targetBitrate == null) {
            return pool.maxWithOrNull(audioQualityComparator(targetContainer))
        }

        return pool.minWithOrNull(
            compareBy<Format>(
                { format ->
                    val br = extractAudioBitrateKbps(format)
                    if (br != null) abs(br - targetBitrate) else Int.MAX_VALUE
                },
                { format ->
                    // On equal distance, prefer bitrate >= target so we don't needlessly down-quality
                    val br = extractAudioBitrateKbps(format) ?: 0
                    if (br >= targetBitrate) 0 else 1
                },
                { format -> -audioContainerAffinity(format, targetContainer) },
                { format -> -(extractAudioBitrateKbps(format) ?: 0) },
                { format -> -format.filesize }
            )
        )
    }

    /**
     * Selects the best audio-only stream to pair with a video-only DASH stream.
     * Prefers `m4a` / `aac` when [preferM4aForFastRemux] is true so MP4 muxing runs without transcoding.
     */
    fun resolveBestPairedAudio(formats: List<Format>, preferM4aForFastRemux: Boolean = true): Format? {
        val audioFormats = formats.filter(::isAudioOnlyFormat)
        if (audioFormats.isEmpty()) return null

        val preferredPool = if (preferM4aForFastRemux) {
            audioFormats.filter { matchesAudioContainer(it, "m4a") }.ifEmpty { audioFormats }
        } else {
            audioFormats
        }

        return preferredPool.maxWithOrNull(
            compareBy<Format>(
                { extractAudioBitrateKbps(it) ?: 0 },
                { it.filesize }
            )
        )
    }

    fun isVideoFormat(format: Format): Boolean {
        val vcodec = format.vcodec.trim()
        return vcodec.isNotBlank() && !vcodec.equals("none", ignoreCase = true)
    }

    fun isAudioOnlyFormat(format: Format): Boolean {
        if (isVideoFormat(format)) return false
        val acodec = format.acodec.trim()
        if (acodec.isNotBlank() && !acodec.equals("none", ignoreCase = true)) return true
        if (format.format_note.contains("audio", ignoreCase = true)) return true
        return format.container.trim().lowercase() in AUDIO_CONTAINERS
    }

    fun isVideoOnlyFormat(format: Format): Boolean {
        if (!isVideoFormat(format)) return false
        val acodec = format.acodec.trim()
        return acodec.isBlank() || acodec.equals("none", ignoreCase = true)
    }

    fun extractVideoHeight(format: Format): Int? {
        val directWidth = format.width?.takeIf { it > 0 }
        val directHeight = format.height?.takeIf { it > 0 }
        if (directWidth != null && directHeight != null) {
            return minOf(directWidth, directHeight)
        }

        val note = format.format_note
        HEIGHT_P_REGEX.find(note)?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }?.let {
            return it
        }
        DIMENSION_REGEX.find(note)?.let { match ->
            val w = match.groupValues.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }
            val h = match.groupValues.getOrNull(2)?.toIntOrNull()?.takeIf { it > 0 }
            if (w != null && h != null) return minOf(w, h)
        }
        return directHeight
    }

    fun extractAudioBitrateKbps(format: Format, fallbackBitratePref: String = ""): Int? {
        parseBitrateKbps(format.tbr)?.let { return it }
        parseBitrateKbps(format.format_note)?.let { return it }
        parseBitrateKbps(fallbackBitratePref)?.let { return it }
        return null
    }

    fun parseBitrateKbps(raw: String?): Int? {
        val text = raw?.trim().orEmpty()
        if (text.isBlank()) return null

        BITRATE_REGEX.find(text)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let { kbps ->
            if (kbps > 0.0) return kbps.roundToInt()
        }
        PURE_NUMBER_REGEX.find(text)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let { value ->
            if (value <= 0.0) return null
            return if (value >= 10_000.0) (value / 1000.0).roundToInt() else value.roundToInt()
        }
        return null
    }

    fun parseTbrKbpsDouble(raw: String?): Double? {
        val text = raw?.trim().orEmpty()
        if (text.isBlank()) return null
        BITRATE_REGEX.find(text)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let { kbps ->
            if (kbps > 0.0) return kbps
        }
        PURE_NUMBER_REGEX.find(text)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let { value ->
            if (value <= 0.0) return null
            return if (value >= 10_000.0) value / 1000.0 else value
        }
        return null
    }

    /**
     * Codec priority favoring fast-remux H.264/AVC in MP4 first, then VP9, then AV1.
     */
    fun videoCodecPriority(format: Format): Int {
        val vcodec = format.vcodec.trim().lowercase()
        val container = format.container.trim().lowercase()
        val isMp4 = container == "mp4" || container == "mpeg_4" || container == "m4v"
        return when {
            vcodec.contains("avc") || vcodec.contains("h264") || vcodec.contains("h.264") ->
                if (isMp4) 40 else 35
            vcodec.contains("vp9") || vcodec.contains("vp09") -> 25
            vcodec.contains("av01") || vcodec.contains("av1") -> 15
            vcodec.contains("hev") || vcodec.contains("hvc") || vcodec.contains("h265") -> 10
            else -> 5
        }
    }

    fun matchesVideoContainer(format: Format, targetContainer: String): Boolean {
        if (targetContainer.isBlank()) return false
        val c = format.container.trim().lowercase()
        return when (targetContainer.lowercase()) {
            "mp4" -> c == "mp4" || c == "mpeg_4"
            "webm" -> c == "webm"
            else -> c == targetContainer.lowercase()
        }
    }

    fun matchesAudioContainer(format: Format, targetContainer: String): Boolean {
        if (targetContainer.isBlank()) return false
        val c = format.container.trim().lowercase()
        val ac = format.acodec.trim().lowercase()
        return when (targetContainer.lowercase()) {
            "m4a" -> c == "m4a" || c == "mp4" || ac.contains("mp4a") || ac.contains("aac")
            "webm", "opus" -> c == "webm" || c == "opus" || ac.contains("opus")
            else -> c == targetContainer.lowercase() || ac.contains(targetContainer.lowercase())
        }
    }

    private fun videoFastRemuxComparator(preferredContainer: String): Comparator<Format> =
        compareBy<Format>(
            { videoCodecPriority(it) },
            { if (preferredContainer.isNotBlank() && matchesVideoContainer(it, preferredContainer)) 1 else 0 },
            { parseTbrKbpsDouble(it.tbr) ?: 0.0 },
            { it.filesize }
        )

    private fun audioQualityComparator(targetContainer: String): Comparator<Format> =
        compareBy<Format>(
            { audioContainerAffinity(it, targetContainer) },
            { extractAudioBitrateKbps(it) ?: 0 },
            { it.filesize }
        )

    private fun audioContainerAffinity(format: Format, targetContainer: String): Int {
        if (targetContainer.isNotBlank() && matchesAudioContainer(format, targetContainer)) return 2
        if (matchesAudioContainer(format, "m4a")) return 1
        return 0
    }
}
