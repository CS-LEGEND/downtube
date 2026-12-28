package com.deniscerri.ytdl.ui.discover

import android.annotation.SuppressLint
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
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
import com.deniscerri.ytdl.database.enums.DownloadType
import com.deniscerri.ytdl.database.viewmodel.DownloadCardViewModel
import com.deniscerri.ytdl.database.viewmodel.DownloadViewModel
import com.deniscerri.ytdl.ui.downloadcard.DownloadSheetRouter
import com.deniscerri.ytdl.ui.more.cookies.ConnectedAccountsBottomSheetDialog
import com.deniscerri.ytdl.util.ThemeUtil
import com.deniscerri.ytdl.util.simple.AccountConnectionManager
import com.deniscerri.ytdl.util.simple.AccountCookieAnalyzer
import com.deniscerri.ytdl.util.simple.ClipboardLinkGuard
import com.deniscerri.ytdl.util.simple.MediaUrlDetector
import com.deniscerri.ytdl.util.simple.QuickSiteCatalog
import com.deniscerri.ytdl.util.simple.QuickSiteId
import com.deniscerri.ytdl.util.simple.QuickSiteTile
import com.deniscerri.ytdl.util.simple.SupportedAccountProvider
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.android.material.progressindicator.LinearProgressIndicator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * SnapTube-grade Discover Hub & Built-in Browser:
 * - Visual 4-column Quick-Sites Launchpad + dismissible 1-line tip card
 * - Toggleable embedded WebView with sleek Home/Back/Reload + clean host pill mini-strip
 * - Rounded 48dp omnibox with inline Paste/Clear, 2dp loading bar, slide-up Clipboard Banner,
 *   and spring-animated coral-crimson Download FAB honoring ANIMATOR_DURATION_SCALE.
 */
class DiscoverFragment : Fragment() {

    companion object {
        private const val KEY_LAST_URL = "discover_last_url"
        private const val KEY_BROWSER_ACTIVE = "discover_browser_active"
        private const val PREF_TIP_DISMISSED = "discover_tip_dismissed"

        private val clipboardLinkGuard = ClipboardLinkGuard.shared
    }

    private lateinit var preferences: SharedPreferences
    private lateinit var downloadViewModel: DownloadViewModel
    private lateinit var downloadCardViewModel: DownloadCardViewModel

    private var webView: WebView? = null
    private var topBar: View? = null
    private var browserStrip: View? = null
    private var homeBtn: ImageButton? = null
    private var backBtn: ImageButton? = null
    private var reloadBtn: ImageButton? = null
    private var hostPill: TextView? = null
    private var omnibox: EditText? = null
    private var pasteBtn: ImageButton? = null
    private var clearBtn: ImageButton? = null
    private var accountChip: Chip? = null
    private var progressIndicator: LinearProgressIndicator? = null
    private var launchpadScroll: View? = null
    private var quickSitesGrid: GridLayout? = null
    private var tipCard: View? = null
    private var tipDismissBtn: ImageButton? = null
    private var downloadFab: ExtendedFloatingActionButton? = null
    private var clipboardBanner: MaterialCardView? = null
    private var clipboardUrlView: TextView? = null
    private var clipboardDownloadBtn: MaterialButton? = null
    private var clipboardDismissBtn: ImageButton? = null

    private var currentUrl: String = ""
    private var isBrowserActive: Boolean = false
    private var pendingClipboardUrl: String? = null
    private var isFabShowing: Boolean = false

    private val backPressedCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            val wv = webView
            if (isBrowserActive && wv != null && wv.canGoBack()) {
                wv.goBack()
            } else if (isBrowserActive) {
                showLaunchpad()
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
        savedInstanceState?.let {
            currentUrl = it.getString(KEY_LAST_URL, "")
            isBrowserActive = it.getBoolean(KEY_BROWSER_ACTIVE, false) && !QuickSiteCatalog.isLaunchpadUrl(currentUrl)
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
        setupLaunchpad()
        setupClipboardBanner()
        setupAccountChip()
        setupWebView()
        setupDownloadFab()

        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backPressedCallback)

        if (isBrowserActive && currentUrl.isNotBlank()) {
            openUrlInBrowser(currentUrl)
        } else {
            showLaunchpad()
        }
    }

    override fun onResume() {
        super.onResume()
        webView?.onResume()
        webView?.resumeTimers()
        refreshAccountChipStatus()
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
        outState.putBoolean(KEY_BROWSER_ACTIVE, isBrowserActive)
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
        browserStrip = null
        homeBtn = null
        backBtn = null
        reloadBtn = null
        hostPill = null
        omnibox = null
        pasteBtn = null
        clearBtn = null
        accountChip = null
        progressIndicator = null
        launchpadScroll = null
        quickSitesGrid = null
        tipCard = null
        tipDismissBtn = null
        downloadFab = null
        clipboardBanner = null
        clipboardUrlView = null
        clipboardDownloadBtn = null
        clipboardDismissBtn = null
        isFabShowing = false
        super.onDestroyView()
    }

    fun scrollToTopOrHome() {
        if (!isBrowserActive) return
        val wv = webView ?: return
        if (wv.scrollY > 0) {
            wv.scrollTo(0, 0)
        } else {
            showLaunchpad()
        }
    }

    private fun bindViews(view: View) {
        topBar = view.findViewById(R.id.discover_top_bar)
        browserStrip = view.findViewById(R.id.discover_browser_strip)
        homeBtn = view.findViewById(R.id.discover_home_btn)
        backBtn = view.findViewById(R.id.discover_back_btn)
        reloadBtn = view.findViewById(R.id.discover_reload_btn)
        hostPill = view.findViewById(R.id.discover_host_pill)
        omnibox = view.findViewById(R.id.discover_omnibox)
        pasteBtn = view.findViewById(R.id.discover_paste_btn)
        clearBtn = view.findViewById(R.id.discover_clear_btn)
        accountChip = view.findViewById(R.id.discover_account_chip)
        progressIndicator = view.findViewById(R.id.discover_progress)
        launchpadScroll = view.findViewById(R.id.discover_launchpad_scroll)
        quickSitesGrid = view.findViewById(R.id.discover_quick_sites_grid)
        tipCard = view.findViewById(R.id.discover_tip_card)
        tipDismissBtn = view.findViewById(R.id.discover_tip_dismiss_btn)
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
            bar.setPaddingRelative(bar.paddingStart, baseTop + sysBars.top, bar.paddingEnd, bar.paddingBottom)
            insets
        }
    }

    private fun setupOmnibox() {
        homeBtn?.setOnClickListener { showLaunchpad() }

        backBtn?.setOnClickListener {
            if (webView?.canGoBack() == true) {
                webView?.goBack()
            } else {
                showLaunchpad()
            }
        }

        reloadBtn?.setOnClickListener {
            webView?.reload()
        }

        pasteBtn?.setOnClickListener { handlePasteAction() }

        clearBtn?.setOnClickListener {
            omnibox?.text?.clear()
            omnibox?.requestFocus()
        }

        omnibox?.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val hasText = !s.isNullOrEmpty()
                clearBtn?.isVisible = hasText
                pasteBtn?.isVisible = !hasText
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

    private fun setupLaunchpad() {
        val grid = quickSitesGrid ?: return
        grid.removeAllViews()
        val inflater = LayoutInflater.from(requireContext())

        QuickSiteCatalog.defaultSites.forEachIndexed { index, tile ->
            val tileView = inflater.inflate(R.layout.item_quick_site_tile, grid, false)
            val badgeBg = tileView.findViewById<View>(R.id.quick_site_badge_bg)
            val badgeText = tileView.findViewById<TextView>(R.id.quick_site_badge_text)
            val badgeIcon = tileView.findViewById<ImageView>(R.id.quick_site_badge_icon)
            val labelView = tileView.findViewById<TextView>(R.id.quick_site_label)

            labelView.text = resolveTileLabel(tile)
            if (tile.isPasteAction) {
                val containerColor = MaterialColors.getColor(tileView, com.google.android.material.R.attr.colorPrimaryContainer)
                val onContainerColor = MaterialColors.getColor(tileView, com.google.android.material.R.attr.colorOnPrimaryContainer)
                badgeBg.backgroundTintList = ColorStateList.valueOf(containerColor)
                badgeText.isVisible = false
                badgeIcon.isVisible = true
                badgeIcon.setImageResource(R.drawable.ic_clipboard)
                badgeIcon.imageTintList = ColorStateList.valueOf(onContainerColor)
            } else {
                val brandColor = ContextCompat.getColor(requireContext(), resolveTileColorRes(tile.id))
                badgeBg.backgroundTintList = ColorStateList.valueOf(brandColor)
                badgeText.isVisible = true
                badgeIcon.isVisible = false
                badgeText.text = tile.shortBadge
            }

            val row = index / 4
            val col = index % 4
            tileView.layoutParams = GridLayout.LayoutParams(
                GridLayout.spec(row, 1),
                GridLayout.spec(col, 1, 1f)
            ).apply {
                width = 0
                height = GridLayout.LayoutParams.WRAP_CONTENT
            }

            tileView.setOnClickListener {
                if (tile.isPasteAction) {
                    handlePasteAction()
                } else {
                    tile.url?.let { openUrlInBrowser(it) }
                }
            }
            grid.addView(tileView)
        }

        val dismissed = preferences.getBoolean(PREF_TIP_DISMISSED, false)
        tipCard?.isVisible = !dismissed
        tipDismissBtn?.setOnClickListener {
            preferences.edit().putBoolean(PREF_TIP_DISMISSED, true).apply()
            tipCard?.isVisible = false
        }
    }

    private fun resolveTileLabel(tile: QuickSiteTile): String = when (tile.id) {
        QuickSiteId.YOUTUBE -> getString(R.string.discover_shortcut_youtube)
        QuickSiteId.INSTAGRAM -> getString(R.string.discover_shortcut_instagram)
        QuickSiteId.TIKTOK -> getString(R.string.discover_shortcut_tiktok)
        QuickSiteId.FACEBOOK -> getString(R.string.discover_shortcut_facebook)
        QuickSiteId.X -> getString(R.string.discover_site_x)
        QuickSiteId.SOUNDCLOUD -> getString(R.string.discover_site_soundcloud)
        QuickSiteId.VIMEO -> getString(R.string.discover_site_vimeo)
        QuickSiteId.PASTE_LINK -> getString(R.string.discover_shortcut_paste)
    }

    private fun resolveTileColorRes(id: QuickSiteId): Int = when (id) {
        QuickSiteId.YOUTUBE -> R.color.brand_youtube_bg
        QuickSiteId.INSTAGRAM -> R.color.brand_instagram_bg
        QuickSiteId.TIKTOK -> R.color.brand_tiktok_bg
        QuickSiteId.FACEBOOK -> R.color.brand_facebook_bg
        QuickSiteId.X -> R.color.brand_x_bg
        QuickSiteId.SOUNDCLOUD -> R.color.brand_soundcloud_bg
        QuickSiteId.VIMEO -> R.color.brand_vimeo_bg
        QuickSiteId.PASTE_LINK -> R.color.downtube_badge_last_used_bg
    }

    private fun showLaunchpad() {
        isBrowserActive = false
        launchpadScroll?.isVisible = true
        webView?.isVisible = false
        browserStrip?.isVisible = false
        progressIndicator?.isVisible = false
        setDownloadFabVisible(false)
        backPressedCallback.isEnabled = false
        if (omnibox?.hasFocus() != true) {
            omnibox?.setText("")
        }
    }

    private fun openUrlInBrowser(url: String) {
        isBrowserActive = true
        currentUrl = url
        launchpadScroll?.isVisible = false
        webView?.isVisible = true
        browserStrip?.isVisible = true
        backPressedCallback.isEnabled = true
        updateHostPill(url)
        webView?.loadUrl(url)
    }

    private fun handlePasteAction() {
        val clipText = readClipboardTextSafely()
        val url = MediaUrlDetector.extractFirstSupportedUrl(clipText)
        if (url != null) {
            clipboardLinkGuard.markHandled(url)
            hideClipboardBanner()
            triggerSimpleDownload(url, titleHint = "")
        } else {
            Toast.makeText(requireContext(), R.string.discover_clipboard_empty, Toast.LENGTH_SHORT).show()
        }
    }

    private fun handleOmniboxSubmit(rawInput: String) {
        when (val action = MediaUrlDetector.resolveOmniboxInput(rawInput)) {
            is MediaUrlDetector.OmniboxAction.DownloadOrLoadUrl -> {
                clipboardLinkGuard.markHandled(action.url)
                openUrlInBrowser(action.url)
                triggerSimpleDownload(action.url, titleHint = "")
            }
            is MediaUrlDetector.OmniboxAction.LoadUrl -> {
                openUrlInBrowser(action.url)
            }
            is MediaUrlDetector.OmniboxAction.SearchYouTube -> {
                openUrlInBrowser(action.searchUrl)
            }
        }
    }

    private fun setupClipboardBanner() {
        clipboardDownloadBtn?.setOnClickListener {
            val url = pendingClipboardUrl ?: return@setOnClickListener
            clipboardLinkGuard.markHandled(url)
            hideClipboardBanner()
            pendingClipboardUrl = null
            triggerSimpleDownload(url, titleHint = "")
        }

        clipboardDismissBtn?.setOnClickListener {
            val url = pendingClipboardUrl
            if (url != null) {
                clipboardLinkGuard.dismiss(url)
            }
            hideClipboardBanner()
            pendingClipboardUrl = null
        }
    }

    private fun showClipboardBanner(url: String) {
        val banner = clipboardBanner ?: return
        clipboardUrlView?.text = url
        if (banner.isVisible) return
        banner.isVisible = true
        if (animationsEnabled()) {
            banner.alpha = 0f
            banner.translationY = 48f
            banner.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(220L)
                .start()
        } else {
            banner.alpha = 1f
            banner.translationY = 0f
        }
    }

    private fun hideClipboardBanner() {
        val banner = clipboardBanner ?: return
        if (!banner.isVisible) return
        if (animationsEnabled()) {
            banner.animate()
                .alpha(0f)
                .translationY(32f)
                .setDuration(160L)
                .withEndAction { banner.isVisible = false }
                .start()
        } else {
            banner.isVisible = false
        }
    }

    private fun setupAccountChip() {
        accountChip?.setOnClickListener {
            val existing = childFragmentManager.findFragmentByTag("ConnectedAccountsBottomSheetDialog")
            if (existing == null) {
                ConnectedAccountsBottomSheetDialog(
                    onStatusChanged = {
                        refreshAccountChipStatus()
                        if (isBrowserActive) webView?.reload()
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
                if (!isBrowserActive) {
                    bar.isVisible = false
                    return
                }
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

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                updateActiveUrl(url)
            }
        }
    }

    private fun updateActiveUrl(url: String?) {
        if (!isBrowserActive || url.isNullOrBlank() || url == "about:blank") return
        currentUrl = url
        updateHostPill(url)
        if (omnibox?.hasFocus() != true) {
            omnibox?.setText(url)
        }
        val canGoBack = webView?.canGoBack() == true
        backPressedCallback.isEnabled = isBrowserActive
        backBtn?.alpha = if (canGoBack) 1.0f else 0.65f

        val isDownloadable = MediaUrlDetector.isDownloadableMediaUrl(url)
        setDownloadFabVisible(isDownloadable)
    }

    private fun updateHostPill(url: String) {
        val host = QuickSiteCatalog.extractCleanHost(url)
        hostPill?.text = host
        hostPill?.isVisible = host.isNotBlank()
    }

    private fun setupDownloadFab() {
        downloadFab?.setOnClickListener {
            val activeUrl = webView?.url?.takeIf { it.isNotBlank() } ?: currentUrl
            val pageTitle = webView?.title.orEmpty()
            if (activeUrl.isNotBlank()) {
                clipboardLinkGuard.markHandled(activeUrl)
                triggerSimpleDownload(activeUrl, titleHint = pageTitle)
            }
        }
    }

    private fun setDownloadFabVisible(visible: Boolean) {
        val fab = downloadFab ?: return
        if (visible == isFabShowing && fab.isVisible == visible) return
        isFabShowing = visible

        if (!animationsEnabled()) {
            fab.animate().cancel()
            fab.scaleX = 1f
            fab.scaleY = 1f
            fab.alpha = 1f
            fab.isVisible = visible
            return
        }

        if (visible) {
            fab.animate().cancel()
            fab.isVisible = true
            fab.scaleX = 0.72f
            fab.scaleY = 0.72f
            fab.alpha = 0f
            fab.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(260L)
                .setInterpolator(OvershootInterpolator(1.35f))
                .start()
        } else {
            fab.animate().cancel()
            fab.animate()
                .scaleX(0.75f)
                .scaleY(0.75f)
                .alpha(0f)
                .setDuration(150L)
                .withEndAction { fab.isVisible = false }
                .start()
        }
    }

    private fun checkClipboardForLink() {
        if (!isAdded) return
        val clipText = readClipboardTextSafely()
        val freshUrl = clipboardLinkGuard.evaluate(clipText)
        if (freshUrl != null && freshUrl != currentUrl) {
            pendingClipboardUrl = freshUrl
            showClipboardBanner(freshUrl)
        } else {
            pendingClipboardUrl = null
            hideClipboardBanner()
        }
    }

    private fun readClipboardTextSafely(): String? = runCatching {
        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return@runCatching null
        if (!clipboard.hasPrimaryClip()) return@runCatching null
        val desc = clipboard.primaryClipDescription
        if (desc == null || !(desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) || desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML))) {
            return@runCatching null
        }
        clipboard.primaryClip?.getItemAt(0)?.coerceToText(requireContext())?.toString()
    }.getOrNull()

    private fun triggerSimpleDownload(url: String, titleHint: String) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return
        val resultItem = downloadViewModel.createEmptyResultItem(cleanUrl).apply {
            if (titleHint.isNotBlank() && title.isBlank()) {
                title = titleHint.removeSuffix(" - YouTube").trim()
            }
        }
        downloadCardViewModel.setResultItem(resultItem)
        downloadCardViewModel.setDownloadItem(null)

        val destinationId = DownloadSheetRouter.destinationId(
            prefs = preferences,
            resultItem = resultItem,
            type = DownloadType.video,
            isPlaylistOrBatch = false
        )
        runCatching {
            findNavController().navigate(
                destinationId,
                bundleOf("type" to DownloadType.video)
            )
        }
    }

    private fun animationsEnabled(): Boolean {
        val scale = runCatching {
            Settings.Global.getFloat(
                requireContext().contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        }.getOrDefault(1f)
        return scale > 0f
    }

    private fun hideKeyboard(view: View) {
        val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
    }
}
