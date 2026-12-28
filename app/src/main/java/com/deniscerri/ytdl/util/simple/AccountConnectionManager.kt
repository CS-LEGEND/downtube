package com.deniscerri.ytdl.util.simple

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.webkit.CookieManager
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import com.deniscerri.ytdl.database.DBManager
import com.deniscerri.ytdl.database.models.CookieItem
import com.deniscerri.ytdl.database.repository.CookieRepository

/**
 * Coordinates connection status, session saving, and full Sign Out hygiene across
 * [CookieRepository], `cookies.txt`, Android WebView's [CookieManager], and `SharedPreferences`.
 * Never logs raw cookie values.
 */
class AccountConnectionManager(context: Context) {

    enum class ConnectionState {
        CONNECTED,
        NOT_CONNECTED,
        NEEDS_REFRESH
    }

    data class AccountStatus(
        val provider: SupportedAccountProvider,
        val state: ConnectionState,
        val connectedAtEpochMs: Long
    )

    private val app: Application = context.applicationContext as Application
    private val prefs: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(app)
    private val repository: CookieRepository = CookieRepository(DBManager.getInstance(app).cookieDao, app)

    fun getStatus(provider: SupportedAccountProvider): AccountStatus {
        val matchingEntries = findMatchingEntries(provider)
        val connectedAt = prefs.getLong(connectedAtKey(provider), 0L)

        if (matchingEntries.isEmpty()) {
            return AccountStatus(provider, ConnectionState.NOT_CONNECTED, 0L)
        }

        val hasEnabledAuth = matchingEntries.any { item ->
            item.enabled && AccountCookieAnalyzer.isNetscapeContentAuthenticated(provider, item.content)
        }
        val state = if (hasEnabledAuth && prefs.getBoolean("use_cookies", false)) {
            ConnectionState.CONNECTED
        } else {
            ConnectionState.NEEDS_REFRESH
        }

        return AccountStatus(provider, state, connectedAt)
    }

    fun getAllStatuses(): List<AccountStatus> =
        SupportedAccountProvider.entries.map(::getStatus)

    fun isConnected(provider: SupportedAccountProvider): Boolean =
        getStatus(provider).state == ConnectionState.CONNECTED

    /**
     * Saves or updates [provider]'s Netscape cookie entry in [CookieRepository], regenerates `cookies.txt`,
     * enables `use_cookies`, and syncs `useragent_header` to the sanitized login User-Agent.
     */
    suspend fun saveConnectedSession(
        provider: SupportedAccountProvider,
        netscapeContent: String,
        sanitizedUserAgent: String
    ) {
        val existing = repository.getByURLDescription(provider.canonicalUrl, provider.displayName)
            ?: findMatchingEntries(provider).firstOrNull()

        if (existing != null) {
            existing.url = provider.canonicalUrl
            existing.description = provider.displayName
            existing.content = netscapeContent
            existing.enabled = true
            repository.update(existing)
        } else {
            repository.insert(
                CookieItem(
                    id = 0L,
                    url = provider.canonicalUrl,
                    content = netscapeContent,
                    description = provider.displayName,
                    enabled = true
                )
            )
        }

        repository.updateCookieFile()

        prefs.edit {
            putBoolean("use_cookies", true)
            if (sanitizedUserAgent.isNotBlank()) {
                putString("useragent_header", sanitizedUserAgent)
            }
            putLong(connectedAtKey(provider), System.currentTimeMillis())
        }
    }

    /**
     * Completely signs out [provider]:
     * 1. Deletes matching entries from [CookieRepository]
     * 2. Regenerates `cookies.txt` (and clears cached info jsons)
     * 3. Expires WebView [CookieManager] cookies for [provider]'s domains without nuking other providers
     * 4. Clears connected timestamp
     * 5. Resets `use_cookies = false` if zero cookie entries remain so Milestone 2's fast NewPipe path resumes
     */
    suspend fun signOut(provider: SupportedAccountProvider) {
        val matchingEntries = findMatchingEntries(provider)
        matchingEntries.forEach { entry ->
            repository.delete(entry)
        }

        repository.updateCookieFile()
        clearWebViewCookiesForProvider(provider)

        val remainingCount = repository.getAllEnabled().size
        val keepCookiesEnabled = AccountCookieAnalyzer.shouldKeepCookiesEnabled(remainingCount)

        prefs.edit {
            remove(connectedAtKey(provider))
            if (!keepCookiesEnabled) {
                putBoolean("use_cookies", false)
            }
        }
    }

    private fun findMatchingEntries(provider: SupportedAccountProvider): List<CookieItem> =
        repository.getAll().filter { item ->
            provider.matchesDomain(item.url) ||
                item.description.equals(provider.displayName, ignoreCase = true)
        }

    private fun clearWebViewCookiesForProvider(provider: SupportedAccountProvider) {
        runCatching {
            val cookieManager = CookieManager.getInstance()
            val expiryClause = "Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT"
            for (url in provider.cookieCaptureUrls) {
                val rawHeader = cookieManager.getCookie(url) ?: continue
                val cookies = AccountCookieAnalyzer.parseRawCookieHeader(rawHeader)
                val host = SupportedAccountProvider.extractHost(url) ?: provider.primaryDomain
                val parentDomain = host.split('.').takeLast(2).joinToString(".")
                for (name in cookies.keys) {
                    cookieManager.setCookie(url, "$name=; Path=/; $expiryClause")
                    cookieManager.setCookie(url, "$name=; Path=/; Domain=.$parentDomain; $expiryClause")
                    cookieManager.setCookie(url, "$name=; Path=/; Domain=$host; $expiryClause")
                }
            }
            cookieManager.flush()
        }
    }

    companion object {
        fun connectedAtKey(provider: SupportedAccountProvider): String =
            "account_connected_at_${provider.id}"
    }
}
