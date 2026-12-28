package com.deniscerri.ytdl.util.simple

/**
 * Session-scoped guard ensuring the smart clipboard banner never nags the user repeatedly
 * for the same copied URL once dismissed or acted upon.
 */
class ClipboardLinkGuard {

    companion object {
        val shared = ClipboardLinkGuard()
    }

    private var lastDismissedOrHandledUrl: String? = null

    /**
     * Returns the extracted URL only if it is a supported downloadable/platform URL and differs
     * from [lastDismissedOrHandledUrl]. Returns `null` otherwise.
     */
    fun evaluate(clipboardText: String?): String? {
        val extracted = MediaUrlDetector.extractFirstSupportedUrl(clipboardText) ?: return null
        if (!MediaUrlDetector.isDownloadableMediaUrl(extracted)) return null
        if (extracted == lastDismissedOrHandledUrl) return null
        return extracted
    }

    fun markHandled(url: String) {
        lastDismissedOrHandledUrl = url.trim()
    }

    fun dismiss(url: String) {
        lastDismissedOrHandledUrl = url.trim()
    }

    fun reset() {
        lastDismissedOrHandledUrl = null
    }
}
