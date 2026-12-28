package com.deniscerri.ytdl.ui.more.cookies

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.deniscerri.ytdl.R
import com.deniscerri.ytdl.database.viewmodel.CookieViewModel
import com.deniscerri.ytdl.ui.BaseActivity
import com.deniscerri.ytdl.util.ThemeUtil
import com.deniscerri.ytdl.util.simple.AccountConnectionManager
import com.deniscerri.ytdl.util.simple.AccountCookieAnalyzer
import com.deniscerri.ytdl.util.simple.SupportedAccountProvider
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.LinearProgressIndicator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Guided 1-tap sign-in WebView flow for YouTube and other supported platforms.
 * Automatically detects genuine authenticated session cookies, imports them into
 * [com.deniscerri.ytdl.database.repository.CookieRepository] + `cookies.txt`, enables `use_cookies`,
 * and returns [Activity.RESULT_OK]. Never logs raw cookie values.
 */
class AccountSignInActivity : BaseActivity() {

    private lateinit var provider: SupportedAccountProvider
    private lateinit var cookieViewModel: CookieViewModel
    private lateinit var connectionManager: AccountConnectionManager
    private lateinit var webView: WebView
    private lateinit var progressBar: LinearProgressIndicator
    private lateinit var doneButton: MaterialButton
    private var sanitizedUserAgent: String = ""
    private val isCapturing = AtomicBoolean(false)

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_account_sign_in)

        provider = SupportedAccountProvider.fromId(intent.getStringExtra(EXTRA_PROVIDER_ID))
            ?: SupportedAccountProvider.YOUTUBE
        cookieViewModel = ViewModelProvider(this)[CookieViewModel::class.java]
        connectionManager = AccountConnectionManager(this)

        val toolbar = findViewById<MaterialToolbar>(R.id.account_signin_toolbar)
        toolbar.title = getString(R.string.account_signin_title, provider.displayName)
        toolbar.setNavigationOnClickListener { finishCanceled() }

        doneButton = findViewById(R.id.account_signin_done_btn)
        doneButton.setOnClickListener {
            checkAndCaptureSession(manualTrigger = true, currentUrl = webView.url)
        }

        progressBar = findViewById(R.id.account_signin_progress)
        val privacyBanner = findViewById<View>(R.id.account_signin_privacy_banner)
        findViewById<View>(R.id.account_signin_privacy_dismiss).setOnClickListener {
            privacyBanner.isVisible = false
        }

        webView = findViewById(R.id.account_signin_webview)
        configureWebView(webView)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    finishCanceled()
                }
            }
        })

        webView.loadUrl(provider.loginUrl)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView(view: WebView) {
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(view, true)

        sanitizedUserAgent = AccountCookieAnalyzer.sanitizeUserAgentForGoogleLogin(
            view.settings.userAgentString
        )

        ThemeUtil.applyWebViewTheme(view)
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            javaScriptCanOpenWindowsAutomatically = true
            cacheMode = WebSettings.LOAD_DEFAULT
            userAgentString = sanitizedUserAgent
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                safeBrowsingEnabled = true
            }
        }

        view.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progressBar.isVisible = newProgress in 1..99
                progressBar.progress = newProgress
            }
        }

        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val scheme = request?.url?.scheme?.lowercase().orEmpty()
                // Keep all http/https OAuth/2FA redirects inside this WebView; block external app intents
                return scheme != "http" && scheme != "https"
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                progressBar.isVisible = false
                checkAndCaptureSession(manualTrigger = false, currentUrl = url)
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                checkAndCaptureSession(manualTrigger = false, currentUrl = url)
            }
        }
    }

    private fun checkAndCaptureSession(manualTrigger: Boolean, currentUrl: String?) {
        if (isCapturing.get()) return
        if (!manualTrigger && !provider.isPostLoginPage(currentUrl)) return

        val cookieManager = CookieManager.getInstance()
        cookieManager.flush()

        val cookiesByUrl = collectProviderCookies(cookieManager, currentUrl)
        val authenticated = AccountCookieAnalyzer.isAuthenticated(provider, cookiesByUrl)

        if (!authenticated) {
            if (manualTrigger) {
                Toast.makeText(
                    this,
                    getString(R.string.account_signin_not_complete_hint),
                    Toast.LENGTH_SHORT
                ).show()
            }
            return
        }

        if (!isCapturing.compareAndSet(false, true)) return
        doneButton.isEnabled = false

        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val netscapeText = buildMergedNetscapeContent(cookiesByUrl)
                    connectionManager.saveConnectedSession(
                        provider = provider,
                        netscapeContent = netscapeText,
                        sanitizedUserAgent = sanitizedUserAgent
                    )
                    true
                }.getOrDefault(false)
            }

            if (saved) {
                Toast.makeText(
                    this@AccountSignInActivity,
                    getString(R.string.account_signin_connected_toast, provider.displayName),
                    Toast.LENGTH_SHORT
                ).show()
                setResult(
                    Activity.RESULT_OK,
                    Intent().putExtra(EXTRA_PROVIDER_ID, provider.id)
                )
                finish()
            } else {
                isCapturing.set(false)
                doneButton.isEnabled = true
                Toast.makeText(
                    this@AccountSignInActivity,
                    getString(R.string.account_signin_save_error),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun collectProviderCookies(
        cookieManager: CookieManager,
        currentUrl: String?
    ): Map<String, String> {
        val urls = linkedSetOf<String>()
        urls.addAll(provider.cookieCaptureUrls)
        if (!currentUrl.isNullOrBlank() && currentUrl.startsWith("http")) {
            urls.add(currentUrl)
        }
        val map = linkedMapOf<String, String>()
        for (url in urls) {
            val header = cookieManager.getCookie(url)
            if (!header.isNullOrBlank()) {
                map[url] = header
            }
        }
        return map
    }

    /**
     * Merges WebView SQLite cookies (which retain HttpOnly cookies) with CookieManager cookies
     * formatted by [AccountCookieAnalyzer.buildNetscapeCookiesText].
     */
    private fun buildMergedNetscapeContent(cookiesByUrl: Map<String, String>): String {
        val expiry = (System.currentTimeMillis() / 1000L) + 365L * 24L * 60L * 60L
        val fromManager = AccountCookieAnalyzer.buildNetscapeCookiesText(provider, cookiesByUrl, expiry)
        val fromDb = cookieViewModel.getCookiesFromDB(provider.canonicalUrl).getOrNull().orEmpty()

        return if (fromDb.isNotBlank()) {
            "$fromDb\n$fromManager"
        } else {
            fromManager
        }
    }

    private fun finishCanceled() {
        setResult(Activity.RESULT_CANCELED)
        finish()
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.stopLoading()
            webView.destroy()
        }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_PROVIDER_ID = "extra_account_provider_id"

        fun createIntent(context: Context, provider: SupportedAccountProvider): Intent =
            Intent(context, AccountSignInActivity::class.java).apply {
                putExtra(EXTRA_PROVIDER_ID, provider.id)
            }
    }
}
