package com.deniscerri.ytdl.ui.discover

import android.annotation.SuppressLint
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.preference.PreferenceManager
import com.deniscerri.ytdl.R
import com.deniscerri.ytdl.util.ThemeUtil
import com.deniscerri.ytdl.database.enums.DownloadType
import com.deniscerri.ytdl.database.viewmodel.DownloadCardViewModel
import com.deniscerri.ytdl.database.viewmodel.DownloadViewModel
import com.deniscerri.ytdl.ui.downloadcard.DownloadSheetRouter
import com.deniscerri.ytdl.ui.more.cookies.ConnectedAccountsBottomSheetDialog
import com.deniscerri.ytdl.util.simple.AccountConnectionManager
import com.deniscerri.ytdl.util.simple.AccountCookieAnalyzer
import com.deniscerri.ytdl.util.simple.ClipboardLinkGuard
import com.deniscerri.ytdl.util.simple.MediaUrlDetector
import com.deniscerri.ytdl.util.simple.SupportedAccountProvider
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.android.material.progressindicator.LinearProgressIndicator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * SnapTube-style built-in Discover browser with platform quick-shortcuts, omnibox search/paste,
 * non-nagging clipboard link banner, Milestone 4 shared cookie auth chip, and an animated
 * floating Download FAB that appears whenever the active page is a downloadable media URL.
 */
class DiscoverFragment : Fragment() {

    companion object {
        private const val DEFAULT_HOME_URL = "https://m.youtube.com"
        private const val KEY_LAST_URL = "discover_last_url"

        // Shared across MainActivity and DiscoverFragment so auto-popped clipboard links
        // never re-trigger the inline banner or nag repeatedly for the same URL.
        private val clipboardLinkGuard = ClipboardLinkGuard.shared
    }

    private lateinit var preferences: SharedPreferences
    private lateinit var downloadViewModel: DownloadViewModel
    private lateinit var downloadCardViewModel: DownloadCardViewModel

    private var webView: WebView? = null
    private var topBar: View? = null
    private var backBtn: ImageButton? = null
    private var reloadBtn: ImageButton? = null
    private var omnibox: EditText? = null
    private var clearBtn: ImageButton? = null
    private var accountChip: Chip? = null
    private var progressIndicator: LinearProgressIndicator? = null
    private var downloadFab: ExtendedFloatingActionButton? = null
    private var clipboardBanner: MaterialCardView? = null
    private var clipboardUrlView: TextView? = null
    private var clipboardDownloadBtn: MaterialButton? = null
    private var clipboardDismissBtn: ImageButton? = null

    private var currentUrl: String = DEFAULT_HOME_URL
    private var pendingClipboardUrl: String? = null
    private var isFabShowing: Boolean = false

    private val backPressedCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            val wv = webView
            if (wv != null && wv.canGoBack()) {
                wv.goBack()
            } else {
                isEnabled = false
                requireActivity().onBackPressedDispatcher.onBackPressed()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferences = PreferenceManager.getDefaultSharedPreferences(requireContext())
        downloadViewModel = ViewModelProvider(requireActivity())[DownloadViewModel::class.java]
        downloadCardViewModel = ViewModelProvider(requireActivity())[DownloadCardViewModel::class.java]
        savedInstanceState?.getString(KEY_LAST_URL)?.takeIf { it.isNotBlank() }?.let {
            currentUrl = it
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_discover, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        bindViews(view)
        applyTopInsets(view)
        setupOmnibox()
        setupShortcuts(view)
        setupClipboardBanner()
        setupAccountChip()
        setupWebView()
        setupDownloadFab()

        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backPressedCallback)

        webView?.loadUrl(currentUrl)
    }

    override fun onResume() {
        super.onResume()
        webView?.onResume()
        webView?.resumeTimers()
        refreshAccountChipStatus()
        // Post slightly so Android 10+ window focus is settled before checking clipboard.
        view?.post { checkClipboardForLink() }
    }

    override fun onPause() {
        super.onPause()
        webView?.onPause()
        webView?.pauseTimers()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_LAST_URL, currentUrl)
    }

    override fun onDestroyView() {
        val wv = webView
        webView = null
        if (wv != null) {
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.stopLoading()
            wv.webChromeClient = null
            wv.webViewClient = WebViewClient()
            wv.loadUrl("about:blank")
            wv.removeAllViews()
            wv.destroy()
        }
        topBar = null
        backBtn = null
        reloadBtn = null
        omnibox = null
        clearBtn = null
        accountChip = null
        progressIndicator = null
        downloadFab = null
        clipboardBanner = null
        clipboardUrlView = null
        clipboardDownloadBtn = null
        clipboardDismissBtn = null
        isFabShowing = false
        super.onDestroyView()
    }

    fun scrollToTopOrHome() {
        val wv = webView ?: return
        if (wv.scrollY > 0) {
            wv.scrollTo(0, 0)
        } else if (currentUrl != DEFAULT_HOME_URL) {
            wv.loadUrl(DEFAULT_HOME_URL)
        }
    }

    private fun bindViews(view: View) {
        topBar = view.findViewById(R.id.discover_top_bar)
        backBtn = view.findViewById(R.id.discover_back_btn)
        reloadBtn = view.findViewById(R.id.discover_reload_btn)
        omnibox = view.findViewById(R.id.discover_omnibox)
        clearBtn = view.findViewById(R.id.discover_clear_btn)
        accountChip = view.findViewById(R.id.discover_account_chip)
        progressIndicator = view.findViewById(R.id.discover_progress)
        webView = view.findViewById(R.id.discover_webview)
        downloadFab = view.findViewById(R.id.discover_download_fab)
        clipboardBanner = view.findViewById(R.id.discover_clipboard_banner)
        clipboardUrlView = view.findViewById(R.id.discover_clipboard_url)
        clipboardDownloadBtn = view.findViewById(R.id.discover_clipboard_download_btn)
        clipboardDismissBtn = view.findViewById(R.id.discover_clipboard_dismiss_btn)
    }

    private fun applyTopInsets(view: View) {
        val bar = topBar ?: return
        val baseTop = bar.paddingTop
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            bar.setPadding(bar.paddingLeft, baseTop + sysBars.top, bar.paddingRight, bar.paddingBottom)
            insets
        }
    }

    private fun setupOmnibox() {
        backBtn?.setOnClickListener {
            if (webView?.canGoBack() == true) {
                webView?.goBack()
            }
        }

        reloadBtn?.setOnClickListener {
            webView?.reload()
        }

        clearBtn?.setOnClickListener {
            omnibox?.text?.clear()
            omnibox?.requestFocus()
        }

        omnibox?.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                clearBtn?.isVisible = !s.isNullOrEmpty()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        omnibox?.setOnEditorActionListener { textView, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                val query = textView.text?.toString().orEmpty()
                hideKeyboard(textView)
                textView.clearFocus()
                handleOmniboxSubmit(query)
                true
            } else {
                false
            }
        }
    }

    private fun handleOmniboxSubmit(rawInput: String) {
        when (val action = MediaUrlDetector.resolveOmniboxInput(rawInput)) {
            is MediaUrlDetector.OmniboxAction.DownloadOrLoadUrl -> {
                clipboardLinkGuard.markHandled(action.url)
                webView?.loadUrl(action.url)
                triggerSimpleDownload(action.url, titleHint = "")
            }
            is MediaUrlDetector.OmniboxAction.LoadUrl -> {
                webView?.loadUrl(action.url)
            }
            is MediaUrlDetector.OmniboxAction.SearchYouTube -> {
                webView?.loadUrl(action.searchUrl)
            }
        }
    }

    private fun setupShortcuts(view: View) {
        view.findViewById<Chip>(R.id.shortcut_youtube)?.setOnClickListener {
            webView?.loadUrl("https://m.youtube.com")
        }
        view.findViewById<Chip>(R.id.shortcut_instagram)?.setOnClickListener {
            webView?.loadUrl("https://www.instagram.com")
        }
        view.findViewById<Chip>(R.id.shortcut_tiktok)?.setOnClickListener {
            webView?.loadUrl("https://www.tiktok.com")
        }
        view.findViewById<Chip>(R.id.shortcut_facebook)?.setOnClickListener {
            webView?.loadUrl("https://m.facebook.com")
        }
        view.findViewById<Chip>(R.id.shortcut_paste_link)?.setOnClickListener {
            val clipText = readClipboardTextSafely()
            val url = MediaUrlDetector.extractFirstSupportedUrl(clipText)
            if (url != null) {
                clipboardLinkGuard.markHandled(url)
                clipboardBanner?.isVisible = false
                triggerSimpleDownload(url, titleHint = "")
            } else {
                Toast.makeText(requireContext(), R.string.discover_clipboard_empty, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setupClipboardBanner() {
        clipboardDownloadBtn?.setOnClickListener {
            val url = pendingClipboardUrl ?: return@setOnClickListener
            clipboardLinkGuard.markHandled(url)
            clipboardBanner?.isVisible = false
            pendingClipboardUrl = null
            triggerSimpleDownload(url, titleHint = "")
        }

        clipboardDismissBtn?.setOnClickListener {
            val url = pendingClipboardUrl
            if (url != null) {
                clipboardLinkGuard.dismiss(url)
            }
            clipboardBanner?.isVisible = false
            pendingClipboardUrl = null
        }
    }

    private fun setupAccountChip() {
        accountChip?.setOnClickListener {
            val existing = childFragmentManager.findFragmentByTag("ConnectedAccountsBottomSheetDialog")
            if (existing == null) {
                ConnectedAccountsBottomSheetDialog(
                    onStatusChanged = {
                        refreshAccountChipStatus()
                        // Reload current page so WebView picks up refreshed cookies immediately.
                        webView?.reload()
                    }
                ).show(childFragmentManager, "ConnectedAccountsBottomSheetDialog")
            }
        }
    }

    private fun refreshAccountChipStatus() {
        val chip = accountChip ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val ytConnected = withContext(Dispatchers.IO) {
                AccountConnectionManager(requireContext()).isConnected(SupportedAccountProvider.YOUTUBE)
            }
            if (!isAdded) return@launch
            chip.text = if (ytConnected) {
                getString(R.string.discover_account_connected)
            } else {
                getString(R.string.account_action_sign_in)
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val wv = webView ?: return
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(wv, true)

        ThemeUtil.applyWebViewTheme(wv)
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = AccountCookieAnalyzer.sanitizeUserAgentForGoogleLogin(userAgentString)
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                val bar = progressIndicator ?: return
                if (newProgress in 1..99) {
                    bar.isVisible = true
                    bar.setProgressCompat(newProgress, true)
                } else {
                    bar.isVisible = false
                }
            }
        }

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                // Keep http/https navigation inside the embedded Discover browser.
                return !(url.startsWith("http://") || url.startsWith("https://"))
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                updateActiveUrl(url)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                updateActiveUrl(url)
            }

            // Critical for SPA navigation on YouTube mobile (m.youtube.com) and TikTok!
            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                updateActiveUrl(url)
            }
        }
    }

    private fun setupDownloadFab() {
        downloadFab?.setOnClickListener {
            val url = webView?.url ?: currentUrl
            if (url.isBlank()) return@setOnClickListener
            val cleanTitle = webView?.title
                ?.removeSuffix(" - YouTube")
                ?.removeSuffix(" | YouTube")
                ?.trim()
                .orEmpty()
            triggerSimpleDownload(url, titleHint = cleanTitle)
        }
    }

    private fun updateActiveUrl(url: String?) {
        if (url.isNullOrBlank() || url == "about:blank") return
        currentUrl = url

        val canGoBack = webView?.canGoBack() == true
        backBtn?.isVisible = canGoBack
        backPressedCallback.isEnabled = canGoBack

        if (omnibox?.hasFocus() == false) {
            val isHome = url.startsWith("https://m.youtube.com/?") || url == "https://m.youtube.com/" || url == DEFAULT_HOME_URL
            omnibox?.setText(if (isHome) "" else url)
        }

        val downloadable = MediaUrlDetector.isDownloadableMediaUrl(url)
        animateDownloadFab(downloadable)
    }

    private fun animateDownloadFab(show: Boolean) {
        val fab = downloadFab ?: return
        if (show == isFabShowing) return
        isFabShowing = show
        fab.animate().cancel()
        if (show) {
            fab.scaleX = 0.85f
            fab.scaleY = 0.85f
            fab.alpha = 0f
            fab.isVisible = true
            fab.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(180L)
                .start()
        } else {
            fab.animate()
                .scaleX(0.85f)
                .scaleY(0.85f)
                .alpha(0f)
                .setDuration(140L)
                .withEndAction { fab.isVisible = false }
                .start()
        }
    }

    private fun triggerSimpleDownload(url: String, titleHint: String) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return
        val item = downloadViewModel.createEmptyResultItem(cleanUrl).apply {
            if (titleHint.isNotBlank()) {
                title = titleHint
            }
        }
        downloadCardViewModel.setResultItem(item)
        downloadCardViewModel.setDownloadItem(null)

        val destId = DownloadSheetRouter.destinationId(
            prefs = preferences,
            resultItem = item,
            type = DownloadType.video,
            isPlaylistOrBatch = false
        )
        runCatching {
            findNavController().navigate(
                destId,
                bundleOf("type" to DownloadType.video)
            )
        }
    }

    private fun checkClipboardForLink() {
        if (!isAdded) return
        val clipText = readClipboardTextSafely()
        val freshUrl = clipboardLinkGuard.evaluate(clipText)
        if (freshUrl != null) {
            pendingClipboardUrl = freshUrl
            clipboardUrlView?.text = freshUrl
            clipboardBanner?.isVisible = true
        } else {
            clipboardBanner?.isVisible = false
            pendingClipboardUrl = null
        }
    }

    private fun readClipboardTextSafely(): String? {
        val cm = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return null
        if (!cm.hasPrimaryClip()) return null
        val desc = cm.primaryClipDescription ?: return null
        val hasText = desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) ||
            desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML)
        if (!hasText) return null
        return runCatching {
            cm.primaryClip?.getItemAt(0)?.coerceToText(requireContext())?.toString()
        }.getOrNull()
    }

    private fun hideKeyboard(view: View) {
        val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
    }
}
