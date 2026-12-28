package com.deniscerri.ytdl.util.simple

import java.util.Locale

/**
 * Pure-Kotlin representation of DownTube's quick-switch language options
 * used by the Me tab Language row and synchronized with Android's official
 * per-app locale API ([androidx.appcompat.app.AppCompatDelegate.setApplicationLocales]).
 */
enum class AppLanguageOption(
    val languageTag: String,
    val nativeLabel: String?
) {
    SYSTEM(languageTag = "", nativeLabel = null),
    ENGLISH(languageTag = "en", nativeLabel = "English"),
    ARABIC(languageTag = "ar", nativeLabel = "العربية");

    companion object {
        private val RTL_LANGUAGE_CODES = setOf(
            "ar", // Arabic
            "fa", // Persian
            "he", // Hebrew
            "iw", // Legacy Hebrew
            "ur", // Urdu
            "ps", // Pashto
            "yi", // Yiddish
            "ji", // Legacy Yiddish
            "dv", // Divehi
            "sd", // Sindhi
            "ku", // Sorani Kurdish
            "ug"  // Uyghur
        )

        /**
         * Maps a BCP-47 language tag (or empty/null for System Default) to the
         * corresponding [AppLanguageOption]. Unknown non-empty tags fall back to [SYSTEM].
         */
        fun fromLanguageTag(rawTag: String?): AppLanguageOption {
            val normalized = normalizePrimaryLanguage(rawTag) ?: return SYSTEM
            return when (normalized) {
                "ar" -> ARABIC
                "en" -> ENGLISH
                else -> SYSTEM
            }
        }

        /**
         * Resolves the BCP-47 tag to pass to `LocaleListCompat.forLanguageTags(...)`.
         * Returns an empty string for [SYSTEM] so Android follows the device locale.
         */
        fun resolveLocaleTag(option: AppLanguageOption): String = option.languageTag

        /**
         * Returns true if the given BCP-47 tag represents a Right-to-Left language.
         */
        fun isRtlLanguageTag(rawTag: String?): Boolean {
            val primary = normalizePrimaryLanguage(rawTag) ?: return false
            return primary in RTL_LANGUAGE_CODES
        }

        private fun normalizePrimaryLanguage(rawTag: String?): String? {
            val trimmed = rawTag?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            val primary = trimmed
                .replace('_', '-')
                .substringBefore('-')
                .lowercase(Locale.US)
            return primary.ifEmpty { null }
        }
    }
}
