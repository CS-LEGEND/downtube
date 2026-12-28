package com.deniscerri.ytdl.ui.downloadcard

import android.content.SharedPreferences
import com.deniscerri.ytdl.R
import com.deniscerri.ytdl.database.enums.DownloadType
import com.deniscerri.ytdl.database.enums.Engine
import com.deniscerri.ytdl.database.models.ResultItem

/**
 * Central routing helper deciding whether a download trigger should open
 * [SimpleDownloadBottomSheetDialog] (Simple Mode) or the legacy tabbed [DownloadBottomSheetDialog] (Pro Mode).
 */
object DownloadSheetRouter {

    const val PREF_SIMPLE_MODE = "simple_mode"

    fun isSimpleModeEnabled(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(PREF_SIMPLE_MODE, true)

    fun shouldUseSimpleSheet(
        prefs: SharedPreferences,
        resultItem: ResultItem?,
        type: DownloadType?,
        isPlaylistOrBatch: Boolean = false
    ): Boolean {
        if (!isSimpleModeEnabled(prefs)) return false
        if (isPlaylistOrBatch) return false
        if (type == DownloadType.command || type == DownloadType.gallery) return false
        if (resultItem != null && resultItem.engine != Engine.ytdlp) return false
        if (isExplicitPlaylistUrl(resultItem?.url)) return false
        return true
    }

    fun destinationId(
        prefs: SharedPreferences,
        resultItem: ResultItem?,
        type: DownloadType?,
        isPlaylistOrBatch: Boolean = false
    ): Int = if (shouldUseSimpleSheet(prefs, resultItem, type, isPlaylistOrBatch)) {
        R.id.simpleDownloadBottomSheetDialog
    } else {
        R.id.downloadBottomSheetDialog
    }

    private fun isExplicitPlaylistUrl(url: String?): Boolean {
        val raw = url?.trim().orEmpty().lowercase()
        if (raw.isBlank()) return false
        return raw.contains("/playlist?") || raw.contains("/playlist/")
    }
}
