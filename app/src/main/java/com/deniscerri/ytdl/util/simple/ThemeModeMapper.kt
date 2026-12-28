package com.deniscerri.ytdl.util.simple

/**
 * Pure-Kotlin theme mode mapping and system-bar contrast helper for DownTube's
 * Light / Dark / System appearance engine.
 *
 * Keeps full backward compatibility with the existing `ytdlnis_theme` preference
 * values (`"Light"`, `"Dark"`, `"System"`) used by [com.deniscerri.ytdl.util.ThemeUtil]
 * and [com.deniscerri.ytdl.util.BackupSettingsUtil].
 */
object ThemeModeMapper {

    enum class AppThemeMode {
        SYSTEM,
        LIGHT,
        DARK
    }

    const val PREF_KEY_THEME = "ytdlnis_theme"
    const val PREF_KEY_ACCENT = "theme_accent"

    const val PREF_VALUE_SYSTEM = "System"
    const val PREF_VALUE_LIGHT = "Light"
    const val PREF_VALUE_DARK = "Dark"

    const val DEFAULT_ACCENT_VALUE = "downtube"

    /**
     * Fresh-install default theme mode for DownTube's consumer Light-first experience.
     */
    fun resolveDefaultThemeMode(): AppThemeMode = AppThemeMode.LIGHT

    /**
     * Maps a persisted `ytdlnis_theme` preference string to [AppThemeMode].
     * Null, blank, or unrecognized values safely fall back to [resolveDefaultThemeMode].
     */
    fun fromPreferenceValue(rawValue: String?): AppThemeMode {
        val normalized = rawValue?.trim()?.lowercase() ?: return resolveDefaultThemeMode()
        return when (normalized) {
            "light" -> AppThemeMode.LIGHT
            "dark" -> AppThemeMode.DARK
            "system" -> AppThemeMode.SYSTEM
            else -> resolveDefaultThemeMode()
        }
    }

    /**
     * Serializes an [AppThemeMode] into the canonical `ytdlnis_theme` preference string.
     */
    fun toPreferenceValue(mode: AppThemeMode): String = when (mode) {
        AppThemeMode.LIGHT -> PREF_VALUE_LIGHT
        AppThemeMode.DARK -> PREF_VALUE_DARK
        AppThemeMode.SYSTEM -> PREF_VALUE_SYSTEM
    }

    /**
     * Determines whether status and navigation bar icons should use dark glyphs on a light
     * system bar (`true`) or light/white glyphs on a dark system bar (`false`).
     *
     * Immersive dark screens such as `MediaPlayerActivity` pass `forceDarkScreen = true`
     * so system bar icons remain white even when the rest of the app is in Light Mode.
     */
    fun shouldUseLightSystemBars(
        isNightModeActive: Boolean,
        forceDarkScreen: Boolean = false
    ): Boolean {
        if (forceDarkScreen) return false
        return !isNightModeActive
    }
}
