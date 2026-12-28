package com.deniscerri.ytdl.util.simple

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import com.deniscerri.ytdl.database.enums.DownloadType
import com.deniscerri.ytdl.database.models.DownloadItem

/**
 * SharedPreferences-backed persistence for the user's last-used download quality.
 * Guarded by [KEY_REMEMBER_LAST_QUALITY] (enabled by default on fresh installs).
 */
class StickyQualityStore(private val prefs: SharedPreferences) {

    constructor(context: Context) : this(PreferenceManager.getDefaultSharedPreferences(context))

    fun isEnabled(): Boolean = prefs.getBoolean(KEY_REMEMBER_LAST_QUALITY, true)

    fun setEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_REMEMBER_LAST_QUALITY, enabled) }
    }

    fun load(): StickyQualityPreference? {
        if (!isEnabled()) return null
        val rawType = prefs.getString(KEY_DOWNLOAD_TYPE, null)?.takeIf { it.isNotBlank() } ?: return null
        val downloadType = runCatching { DownloadType.valueOf(rawType) }.getOrNull() ?: return null
        if (downloadType != DownloadType.video && downloadType != DownloadType.audio) return null

        val rawHeight = prefs.getInt(KEY_VIDEO_HEIGHT, UNSET_INT)
        val rawBitrate = prefs.getInt(KEY_AUDIO_BITRATE_KBPS, UNSET_INT)
        val container = prefs.getString(KEY_CONTAINER, "")?.trim().orEmpty()
        val updatedAt = prefs.getLong(KEY_UPDATED_AT, 0L)

        return StickyQualityPreference(
            downloadType = downloadType,
            videoHeight = rawHeight.takeIf { it > 0 },
            audioBitrateKbps = rawBitrate.takeIf { it > 0 },
            container = container,
            updatedAtEpochMs = updatedAt
        )
    }

    fun save(preference: StickyQualityPreference) {
        if (!isEnabled()) return
        if (preference.downloadType != DownloadType.video && preference.downloadType != DownloadType.audio) return

        val timestamp = if (preference.updatedAtEpochMs > 0L) {
            preference.updatedAtEpochMs
        } else {
            System.currentTimeMillis()
        }

        prefs.edit {
            putString(KEY_DOWNLOAD_TYPE, preference.downloadType.name)
            putInt(KEY_VIDEO_HEIGHT, preference.videoHeight?.takeIf { it > 0 } ?: UNSET_INT)
            putInt(KEY_AUDIO_BITRATE_KBPS, preference.audioBitrateKbps?.takeIf { it > 0 } ?: UNSET_INT)
            putString(KEY_CONTAINER, preference.container.trim().lowercase())
            putLong(KEY_UPDATED_AT, timestamp)
        }
    }

    /**
     * Extracts and saves sticky quality metadata from a queued [DownloadItem].
     * Ignores non-media types (command/gallery) and generic placeholder formats without resolution/bitrate info.
     */
    fun saveFromDownloadItem(item: DownloadItem) {
        if (!isEnabled()) return
        when (item.type) {
            DownloadType.video -> {
                val height = StickyFormatResolver.extractVideoHeight(item.format)
                val container = normalizeContainer(item.container, item.format.container, defaultContainer = "mp4")
                if (height != null || container.isNotBlank()) {
                    save(
                        StickyQualityPreference(
                            downloadType = DownloadType.video,
                            videoHeight = height,
                            audioBitrateKbps = null,
                            container = container,
                            updatedAtEpochMs = System.currentTimeMillis()
                        )
                    )
                }
            }
            DownloadType.audio -> {
                val bitrate = StickyFormatResolver.extractAudioBitrateKbps(
                    item.format,
                    fallbackBitratePref = item.audioPreferences.bitrate
                )
                val container = normalizeContainer(item.container, item.format.container, defaultContainer = "m4a")
                if (bitrate != null || container.isNotBlank()) {
                    save(
                        StickyQualityPreference(
                            downloadType = DownloadType.audio,
                            videoHeight = null,
                            audioBitrateKbps = bitrate,
                            container = container,
                            updatedAtEpochMs = System.currentTimeMillis()
                        )
                    )
                }
            }
            else -> Unit
        }
    }

    fun clear() {
        prefs.edit {
            remove(KEY_DOWNLOAD_TYPE)
            remove(KEY_VIDEO_HEIGHT)
            remove(KEY_AUDIO_BITRATE_KBPS)
            remove(KEY_CONTAINER)
            remove(KEY_UPDATED_AT)
        }
    }

    private fun normalizeContainer(primary: String, fallback: String, defaultContainer: String): String {
        val candidate = primary.trim().lowercase().takeIf { it.isNotBlank() && it != "default" }
            ?: fallback.trim().lowercase().takeIf { it.isNotBlank() && it != "default" }
            ?: defaultContainer
        return candidate
    }

    companion object {
        const val KEY_REMEMBER_LAST_QUALITY = "remember_last_quality"
        const val KEY_DOWNLOAD_TYPE = "simple_sticky_download_type"
        const val KEY_VIDEO_HEIGHT = "simple_sticky_video_height"
        const val KEY_AUDIO_BITRATE_KBPS = "simple_sticky_audio_bitrate_kbps"
        const val KEY_CONTAINER = "simple_sticky_container"
        const val KEY_UPDATED_AT = "simple_sticky_updated_at_ms"
        private const val UNSET_INT = -1
    }
}
