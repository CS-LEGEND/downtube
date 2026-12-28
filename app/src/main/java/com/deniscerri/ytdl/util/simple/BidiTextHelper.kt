package com.deniscerri.ytdl.util.simple

/**
 * Pure-Kotlin Unicode Bidirectional (BiDi) isolation utilities for mixing
 * Arabic RTL UI copy with technical LTR media tokens (`1080p`, `42.5 MB`,
 * `4.2 MB/s`, `youtube.com`, `Downloads/DownTube`, `08:42`) and user-generated
 * titles without punctuation reversal or digit reordering.
 */
object BidiTextHelper {

    /** Unicode Left-to-Right Isolate (U+2066). */
    const val LRI: Char = '\u2066'

    /** Unicode Right-to-Left Isolate (U+2067). */
    const val RLI: Char = '\u2067'

    /** Unicode First Strong Isolate (U+2068). */
    const val FSI: Char = '\u2068'

    /** Unicode Pop Directional Isolate (U+2069). */
    const val PDI: Char = '\u2069'

    /**
     * Wraps a technical LTR token (resolution, file size, speed, URL, path,
     * duration) in Unicode Left-to-Right Isolate markers (`U+2066 ... U+2069`)
     * so slashes, colons, dots, and units never reorder inside Arabic RTL prose.
     */
    fun isolateLtr(text: String): String {
        if (text.isBlank()) return text
        if (text.length >= 2 && text.first() == LRI && text.last() == PDI) return text
        return "$LRI$text$PDI"
    }

    /**
     * Wraps user-generated text (video titles, channel names, filenames) in
     * Unicode First Strong Isolate markers (`U+2068 ... U+2069`) so its
     * direction follows its first strong character without leaking into
     * surrounding RTL or LTR UI text.
     */
    fun isolateAuto(text: String): String {
        if (text.isBlank()) return text
        if (text.length >= 2 && text.first() == FSI && text.last() == PDI) return text
        return "$FSI$text$PDI"
    }

    /**
     * Formats inline technical metrics (e.g., `"64%"`, `"4.2 MB/s"`, `"18s"`)
     * by dropping null/blank items, isolating each token as LTR, and joining
     * them cleanly with [separator].
     */
    fun formatInlineMetrics(
        vararg parts: String?,
        separator: String = " • "
    ): String {
        return parts
            .asSequence()
            .mapNotNull { it?.trim() }
            .filter { it.isNotEmpty() }
            .map { isolateLtr(it) }
            .joinToString(separator)
    }

    /**
     * Converts Arabic-Indic (`٠-٩`) and Eastern Arabic-Indic (`۰-۹`) digits
     * to standard ASCII digits (`0-9`) so technical media tokens (`1080p`,
     * `42.5 MB`, `64%`) remain crisp and consistent across locales.
     */
    fun normalizeAsciiDigits(text: String): String {
        if (text.isEmpty()) return text
        val sb = StringBuilder(text.length)
        for (ch in text) {
            when (ch) {
                in '\u0660'..'\u0669' -> sb.append(('0'.code + (ch.code - '\u0660'.code)).toChar())
                in '\u06F0'..'\u06F9' -> sb.append(('0'.code + (ch.code - '\u06F0'.code)).toChar())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}
