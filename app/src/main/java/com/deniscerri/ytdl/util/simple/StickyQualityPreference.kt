package com.deniscerri.ytdl.util.simple

import com.deniscerri.ytdl.database.enums.DownloadType

/**
 * Snapshot of the user's most recent download quality choice.
 * Used to pre-select the closest compatible format on subsequent downloads.
 */
data class StickyQualityPreference(
    val downloadType: DownloadType,
    val videoHeight: Int? = null,
    val audioBitrateKbps: Int? = null,
    val container: String = "",
    val updatedAtEpochMs: Long = 0L
)
