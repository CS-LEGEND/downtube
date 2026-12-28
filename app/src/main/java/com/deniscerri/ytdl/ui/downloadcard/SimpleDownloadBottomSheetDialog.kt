package com.deniscerri.ytdl.ui.downloadcard

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import androidx.activity.result.contract.ActivityResultContracts
import android.content.DialogInterface
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.preference.PreferenceManager
import com.deniscerri.ytdl.R
import com.deniscerri.ytdl.database.enums.DownloadType
import com.deniscerri.ytdl.database.models.Format
import com.deniscerri.ytdl.database.models.ResultItem
import com.deniscerri.ytdl.database.viewmodel.DownloadCardViewModel
import com.deniscerri.ytdl.database.viewmodel.DownloadViewModel
import com.deniscerri.ytdl.database.viewmodel.FormatViewModel
import com.deniscerri.ytdl.database.viewmodel.ResultViewModel
import com.deniscerri.ytdl.receiver.ShareActivity
import com.deniscerri.ytdl.util.FileUtil
import com.deniscerri.ytdl.ui.more.cookies.AccountSignInActivity
import com.deniscerri.ytdl.util.simple.AccountConnectionManager
import com.deniscerri.ytdl.util.simple.BidiTextHelper
import com.deniscerri.ytdl.util.simple.FriendlyErrorMessage
import com.deniscerri.ytdl.util.simple.SupportedAccountProvider
import com.deniscerri.ytdl.util.simple.SimpleDownloadUiHelper
import com.deniscerri.ytdl.util.simple.SimpleQualityCatalog
import com.deniscerri.ytdl.util.simple.SimpleQualityMapper
import com.deniscerri.ytdl.util.simple.SimpleQualityOption
import com.deniscerri.ytdl.util.simple.StickyQualityStore
import com.facebook.shimmer.ShimmerFrameLayout
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.elevation.SurfaceColors
import com.squareup.picasso.Picasso
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * SnapTube-inspired Simple Mode bottom sheet offering one-tap Music and Video quality selection
 * backed by [SimpleQualityMapper] and [StickyQualityStore], with a seamless escape hatch to
 * the legacy [DownloadBottomSheetDialog].
 */
class SimpleDownloadBottomSheetDialog : BottomSheetDialogFragment() {

    private lateinit var downloadViewModel: DownloadViewModel
    private lateinit var resultViewModel: ResultViewModel
    private lateinit var downloadCardViewModel: DownloadCardViewModel
    private lateinit var formatViewModel: FormatViewModel
    private lateinit var sharedPreferences: SharedPreferences
    private lateinit var stickyQualityStore: StickyQualityStore

    private lateinit var result: ResultItem
    private var requestedType: DownloadType = DownloadType.video
    private var disableUpdateData: Boolean = false
    private var ignoreDuplicates: Boolean = false
    private var fromClipboard: Boolean = false
    private var isHandingOffToAdvanced: Boolean = false
    private var isAwaitingMetadata: Boolean = false
    private var isAwaitingFormats: Boolean = false

    private var catalog: SimpleQualityCatalog? = null
    private var selectedOption: SimpleQualityOption? = null
    private val optionCardBindings = mutableMapOf<String, OptionCardBinding>()

    private val accountSignInLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { activityResult ->
        if (activityResult.resultCode == Activity.RESULT_OK && isAdded) {
            retryFetch()
        }
    }

    // Views
    private lateinit var rootView: View
    private lateinit var copiedLinkHeaderView: TextView
    private lateinit var thumbnailView: ImageView
    private lateinit var durationPillView: TextView
    private lateinit var mediaTitleView: TextView
    private lateinit var mediaSubtitleView: TextView
    private lateinit var loadingContainer: View
    private lateinit var shimmerLayout: ShimmerFrameLayout
    private lateinit var errorContainer: View
    private lateinit var errorTitleView: TextView
    private lateinit var errorSubtitleView: TextView
    private lateinit var errorAuthSlot: LinearLayout
    private lateinit var errorRetryBtn: MaterialButton
    private lateinit var errorAdvancedBtn: MaterialButton
    private lateinit var gridsContainer: View
    private lateinit var musicSection: View
    private lateinit var musicGrid: GridLayout
    private lateinit var videoSection: View
    private lateinit var videoGrid: GridLayout
    private lateinit var storageIcon: ImageView
    private lateinit var storageText: TextView
    private lateinit var advancedOptionsBtn: TextView
    private lateinit var downloadBtn: MaterialButton

    private data class OptionCardBinding(
        val card: MaterialCardView,
        val checkIcon: ImageView
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        downloadViewModel = ViewModelProvider(requireActivity())[DownloadViewModel::class.java]
        resultViewModel = ViewModelProvider(requireActivity())[ResultViewModel::class.java]
        downloadCardViewModel = ViewModelProvider(requireActivity())[DownloadCardViewModel::class.java]
        formatViewModel = ViewModelProvider(requireActivity())[FormatViewModel::class.java]
        sharedPreferences = PreferenceManager.getDefaultSharedPreferences(requireContext())
        stickyQualityStore = StickyQualityStore(sharedPreferences)

        val res = downloadCardViewModel.resultItem
        if (res == null) {
            dismiss()
            return
        }
        result = res
        @Suppress("DEPRECATION")
        requestedType = (arguments?.getSerializable("type") as? DownloadType) ?: DownloadType.video
        disableUpdateData = arguments?.getBoolean("disableUpdateData") == true
        ignoreDuplicates = arguments?.getBoolean("ignore_duplicates") == true
        fromClipboard = arguments?.getBoolean("fromClipboard") == true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::result.isInitialized) {
            downloadCardViewModel.setResultItem(result)
        }
    }

    @SuppressLint("RestrictedApi", "InflateParams")
    override fun setupDialog(dialog: Dialog, style: Int) {
        super.setupDialog(dialog, style)
        if (!::result.isInitialized) return

        rootView = LayoutInflater.from(requireContext()).inflate(R.layout.simple_download_bottom_sheet, null)
        dialog.setContentView(rootView)
        dialog.window?.navigationBarColor = SurfaceColors.SURFACE_1.getColor(requireActivity())

        dialog.setOnShowListener {
            val parent = rootView.parent as? View ?: return@setOnShowListener
            BottomSheetBehavior.from(parent).apply {
                state = BottomSheetBehavior.STATE_EXPANDED
                skipCollapsed = true
            }
        }

        bindViews(rootView)
        renderHeader(result)
        updateStorageRow(estimatedBytes = 0L)
        wireActions()
        observeStreams()
        initializeFormatPipeline()
    }

    private fun bindViews(view: View) {
        copiedLinkHeaderView = view.findViewById(R.id.simple_copied_link_header)
        copiedLinkHeaderView.isVisible = fromClipboard
        thumbnailView = view.findViewById(R.id.simple_thumbnail)
        durationPillView = view.findViewById(R.id.simple_duration_pill)
        mediaTitleView = view.findViewById(R.id.simple_media_title)
        mediaSubtitleView = view.findViewById(R.id.simple_media_subtitle)
        loadingContainer = view.findViewById(R.id.simple_loading_container)
        shimmerLayout = view.findViewById(R.id.simple_shimmer_layout)
        errorContainer = view.findViewById(R.id.simple_error_container)
        errorTitleView = view.findViewById(R.id.simple_error_title)
        errorSubtitleView = view.findViewById(R.id.simple_error_subtitle)
        errorAuthSlot = view.findViewById(R.id.simple_error_auth_slot)
        errorRetryBtn = view.findViewById(R.id.simple_error_retry_btn)
        errorAdvancedBtn = view.findViewById(R.id.simple_error_advanced_btn)
        gridsContainer = view.findViewById(R.id.simple_grids_container)
        musicSection = view.findViewById(R.id.simple_music_section)
        musicGrid = view.findViewById(R.id.simple_music_grid)
        videoSection = view.findViewById(R.id.simple_video_section)
        videoGrid = view.findViewById(R.id.simple_video_grid)
        storageIcon = view.findViewById(R.id.simple_storage_icon)
        storageText = view.findViewById(R.id.simple_storage_text)
        advancedOptionsBtn = view.findViewById(R.id.simple_advanced_options_btn)
        downloadBtn = view.findViewById(R.id.simple_download_btn)
    }

    private fun wireActions() {
        advancedOptionsBtn.setOnClickListener { openAdvancedOptions() }
        errorAdvancedBtn.setOnClickListener { openAdvancedOptions() }
        errorRetryBtn.setOnClickListener { retryFetch() }
        downloadBtn.setOnClickListener { startDownload() }
    }

    private fun renderHeader(item: ResultItem) {
        val displayTitle = item.title.takeIf { it.isNotBlank() }
            ?: item.url.takeIf { it.isNotBlank() }
            ?: getString(R.string.simple_loading_media_title)
        mediaTitleView.text = displayTitle

        val cleanDuration = item.duration.trim().takeIf { it.isNotBlank() && it != "-1" && it != "0" }
        durationPillView.text = cleanDuration.orEmpty()
        durationPillView.isVisible = cleanDuration != null

        val cleanAuthor = item.author.trim()
        mediaSubtitleView.text = cleanAuthor
        mediaSubtitleView.isVisible = cleanAuthor.isNotBlank()

        val thumbUrl = item.thumb.trim()
        if (thumbUrl.isNotBlank()) {
            Picasso.get()
                .load(thumbUrl)
                .placeholder(R.drawable.ic_video)
                .error(R.drawable.ic_video)
                .fit()
                .centerCrop()
                .into(thumbnailView)
        } else {
            thumbnailView.setImageResource(R.drawable.ic_video)
        }
    }

    private fun hasRealFormats(item: ResultItem): Boolean =
        item.formats.isNotEmpty() && item.formats.none { it.format_note.contains("ytdlnisgeneric", ignoreCase = true) }

    private fun initializeFormatPipeline() {
        if (hasRealFormats(result)) {
            renderCatalog(result.formats)
            return
        }
        showLoadingState()
        if ((result.title.isBlank() || result.thumb.isBlank()) && !disableUpdateData) {
            fetchMetadataAndFormats()
        } else {
            fetchFormatsOnly()
        }
    }

    private fun retryFetch() {
        showLoadingState()
        if (result.title.isBlank() || result.thumb.isBlank()) {
            fetchMetadataAndFormats()
        } else {
            fetchFormatsOnly()
        }
    }

    private fun fetchMetadataAndFormats() {
        if (result.url.isBlank()) {
            showFriendlyError(SimpleDownloadUiHelper.mapFriendlyError("not a valid url"))
            return
        }
        isAwaitingMetadata = true
        isAwaitingFormats = false
        lifecycleScope.launch(Dispatchers.IO) {
            resultViewModel.updateItemData(result)
        }
    }

    private fun fetchFormatsOnly() {
        if (result.url.isBlank()) {
            showFriendlyError(SimpleDownloadUiHelper.mapFriendlyError("not a valid url"))
            return
        }
        isAwaitingMetadata = false
        isAwaitingFormats = true
        formatViewModel.updateFormats(listOf(result.url))
    }

    private fun observeStreams() {
        lifecycleScope.launch {
            resultViewModel.updateResultData.collectLatest { items ->
                if (items == null) return@collectLatest
                isAwaitingMetadata = false
                resultViewModel.updateResultData.emit(null)

                if (items.size > 1) {
                    if (activity is ShareActivity) {
                        val ids = items.mapNotNull { it?.id }.toLongArray()
                        runCatching {
                            findNavController().navigate(
                                R.id.action_simpleDownloadBottomSheetDialog_to_selectPlaylistItemsDialog,
                                bundleOf("resultIDs" to ids)
                            )
                        }.onFailure { dismiss() }
                    } else {
                        dismiss()
                    }
                    return@collectLatest
                }

                val updated = items.firstOrNull()
                if (updated != null) {
                    result = updated
                    downloadCardViewModel.setResultItem(updated)
                    renderHeader(updated)
                    if (hasRealFormats(updated)) {
                        renderCatalog(updated.formats)
                    } else {
                        fetchFormatsOnly()
                    }
                } else if (!hasRealFormats(result)) {
                    val lastError = resultViewModel.uiState.value.errorMessage
                    showFriendlyError(SimpleDownloadUiHelper.mapFriendlyError(lastError))
                }
            }
        }

        lifecycleScope.launch {
            resultViewModel.uiState.collectLatest { state ->
                if (!isAwaitingMetadata) return@collectLatest
                val err = state.errorMessage
                if (!state.processing && !err.isNullOrBlank() && !hasRealFormats(result)) {
                    isAwaitingMetadata = false
                    showFriendlyError(SimpleDownloadUiHelper.mapFriendlyError(err))
                }
            }
        }

        lifecycleScope.launch {
            formatViewModel.formatUpdates.collect { event ->
                when (event) {
                    is FormatViewModel.FormatUpdateEvent.Updated -> {
                        if (event.url != result.url) return@collect
                        isAwaitingFormats = false
                        if (event.formats.isNotEmpty()) {
                            result.formats = event.formats.toMutableList()
                            downloadCardViewModel.setResultItem(result)
                            renderCatalog(result.formats)
                        } else {
                            showFriendlyError(SimpleDownloadUiHelper.mapFriendlyError("no formats"))
                        }
                    }
                    is FormatViewModel.FormatUpdateEvent.Unavailable -> {
                        if (event.url != result.url) return@collect
                        isAwaitingFormats = false
                        showFriendlyError(SimpleDownloadUiHelper.mapFriendlyError(event.message))
                    }
                    is FormatViewModel.FormatUpdateEvent.Error -> {
                        if (!isAwaitingFormats) return@collect
                        isAwaitingFormats = false
                        showFriendlyError(SimpleDownloadUiHelper.mapFriendlyError(event.message))
                    }
                }
            }
        }

        lifecycleScope.launch {
            downloadViewModel.alreadyExistsUiState.collectLatest { duplicates ->
                if (duplicates.isNotEmpty() && activity is ShareActivity) {
                    delay(350)
                    runCatching {
                        findNavController().navigate(
                            R.id.action_simpleDownloadBottomSheetDialog_to_downloadsAlreadyExistDialog2,
                            bundleOf("duplicates" to ArrayList(duplicates))
                        )
                    }
                    downloadViewModel.alreadyExistsUiState.value = mutableListOf()
                }
            }
        }
    }

    private fun renderCatalog(formats: List<Format>) {
        val durationSeconds = SimpleDownloadUiHelper.parseDurationToSeconds(result.duration)
        val sticky = stickyQualityStore.load()
        val mapped = SimpleQualityMapper.map(formats, durationSeconds = durationSeconds, sticky = sticky)
        catalog = mapped

        if (mapped.audioOptions.isEmpty() && mapped.videoOptions.isEmpty()) {
            showFriendlyError(SimpleDownloadUiHelper.mapFriendlyError("no usable formats"))
            return
        }

        shimmerLayout.stopShimmer()
        loadingContainer.isVisible = false
        errorContainer.isVisible = false
        gridsContainer.isVisible = true

        optionCardBindings.clear()
        populateGrid(musicGrid, musicSection, mapped.audioOptions)
        populateGrid(videoGrid, videoSection, mapped.videoOptions)

        val allOptions = mapped.videoOptions + mapped.audioOptions
        val initialSelection = allOptions.firstOrNull { it.id == mapped.recommendedOptionId }
            ?: mapped.videoOptions.firstOrNull()
            ?: mapped.audioOptions.firstOrNull()

        if (initialSelection != null) {
            selectOption(initialSelection)
        }
    }

    private fun populateGrid(grid: GridLayout, sectionContainer: View, options: List<SimpleQualityOption>) {
        grid.removeAllViews()
        sectionContainer.isVisible = options.isNotEmpty()
        if (options.isEmpty()) return

        val inflater = LayoutInflater.from(requireContext())
        val gapPx = dpToPx(8)

        options.forEachIndexed { index, option ->
            val cardView = inflater.inflate(R.layout.simple_quality_option_card, grid, false) as MaterialCardView
            val labelView = cardView.findViewById<TextView>(R.id.simple_option_label)
            val sizeView = cardView.findViewById<TextView>(R.id.simple_option_size)
            val badgeView = cardView.findViewById<TextView>(R.id.simple_option_badge)
            val lastUsedView = cardView.findViewById<TextView>(R.id.simple_option_last_used)
            val checkIcon = cardView.findViewById<ImageView>(R.id.simple_option_check)

            labelView.text = option.label

            val sizeLabel = SimpleDownloadUiHelper.formatFileSize(option.estimatedBytes)
            sizeView.text = sizeLabel
            sizeView.isVisible = sizeLabel.isNotBlank()

            val badgeText = option.badge ?: if (option.type == DownloadType.video && option.height != null && option.height <= 360) {
                getString(R.string.simple_data_saver_badge)
            } else {
                null
            }
            badgeView.text = badgeText
            badgeView.isVisible = !badgeText.isNullOrBlank()
            lastUsedView.isVisible = option.isLastUsed

            val col = index % 2
            val row = index / 2
            val params = GridLayout.LayoutParams(
                GridLayout.spec(row, 1),
                GridLayout.spec(col, 1, 1f)
            ).apply {
                width = 0
                height = GridLayout.LayoutParams.WRAP_CONTENT
                marginStart = if (col == 1) gapPx / 2 else 0
                marginEnd = if (col == 0) gapPx / 2 else 0
                topMargin = if (row > 0) gapPx else 0
            }
            cardView.layoutParams = params

            cardView.setOnClickListener { selectOption(option) }
            grid.addView(cardView)
            optionCardBindings[option.id] = OptionCardBinding(cardView, checkIcon)
        }
    }

    private fun selectOption(option: SimpleQualityOption) {
        selectedOption = option

        val colorPrimary = MaterialColors.getColor(rootView, androidx.appcompat.R.attr.colorPrimary)
        val colorPrimaryContainer = MaterialColors.getColor(rootView, com.google.android.material.R.attr.colorPrimaryContainer)
        val colorSurfaceContainerLow = MaterialColors.getColor(rootView, com.google.android.material.R.attr.colorSurfaceContainerLow)
        val colorOutlineVariant = MaterialColors.getColor(rootView, com.google.android.material.R.attr.colorOutlineVariant)

        val selectedStroke = dpToPx(2)
        val unselectedStroke = dpToPx(1)

        val animEnabled = runCatching {
            Settings.Global.getFloat(requireContext().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        }.getOrDefault(true)

        optionCardBindings.forEach { (id, binding) ->
            val isSelected = id == option.id
            val wasSelected = binding.checkIcon.isVisible
            binding.card.strokeWidth = if (isSelected) selectedStroke else unselectedStroke
            binding.card.strokeColor = if (isSelected) colorPrimary else colorOutlineVariant
            binding.card.setCardBackgroundColor(if (isSelected) colorPrimaryContainer else colorSurfaceContainerLow)
            binding.checkIcon.animate().cancel()
            if (isSelected) {
                binding.checkIcon.isVisible = true
                if (!wasSelected && animEnabled) {
                    binding.checkIcon.scaleX = 0.6f
                    binding.checkIcon.scaleY = 0.6f
                    binding.checkIcon.alpha = 0f
                    binding.checkIcon.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .alpha(1f)
                        .setDuration(160L)
                        .start()
                } else {
                    binding.checkIcon.scaleX = 1f
                    binding.checkIcon.scaleY = 1f
                    binding.checkIcon.alpha = 1f
                }
            } else {
                binding.checkIcon.isVisible = false
            }
        }

        val sizeLabel = SimpleDownloadUiHelper.formatFileSize(option.estimatedBytes)
        val isolatedLabel = BidiTextHelper.isolateLtr(option.label)
        downloadBtn.isEnabled = true
        downloadBtn.text = if (sizeLabel.isNotBlank()) {
            getString(R.string.simple_download_cta_with_size, isolatedLabel, BidiTextHelper.isolateLtr(sizeLabel))
        } else {
            getString(R.string.simple_download_cta_with_label, isolatedLabel)
        }

        updateStorageRow(option.estimatedBytes)
    }

    private fun updateStorageRow(estimatedBytes: Long) {
        val availableBytes = queryAvailableStorageBytes()
        if (availableBytes <= 0L) {
            storageText.text = ""
            storageIcon.isVisible = false
            return
        }
        storageIcon.isVisible = true
        val freeFormatted = SimpleDownloadUiHelper.formatFileSize(availableBytes)
        val isLow = SimpleDownloadUiHelper.isStorageLow(estimatedBytes, availableBytes)

        val tintColor = if (isLow) {
            MaterialColors.getColor(rootView, androidx.appcompat.R.attr.colorError)
        } else {
            MaterialColors.getColor(rootView, com.google.android.material.R.attr.colorOnSurfaceVariant)
        }
        storageText.setTextColor(tintColor)
        storageIcon.imageTintList = ColorStateList.valueOf(tintColor)
        val isolatedFree = BidiTextHelper.isolateLtr(freeFormatted)
        storageText.text = if (isLow) {
            getString(R.string.simple_storage_low, isolatedFree)
        } else {
            getString(R.string.simple_storage_free, isolatedFree)
        }
    }

    private fun queryAvailableStorageBytes(): Long = runCatching {
        val pathStr = sharedPreferences.getString("video_path", FileUtil.getDefaultVideoPath())
        val formattedPath = pathStr?.let { FileUtil.formatPath(it) }
        val dir = formattedPath?.let { File(it) }?.takeIf { it.exists() }
            ?: Environment.getExternalStorageDirectory()
        StatFs(dir.absolutePath).availableBytes
    }.getOrDefault(0L)

    private fun showLoadingState() {
        gridsContainer.isVisible = false
        errorContainer.isVisible = false
        errorAuthSlot.removeAllViews()
        errorAuthSlot.isVisible = false
        loadingContainer.isVisible = true
        shimmerLayout.startShimmer()
        downloadBtn.isEnabled = false
        downloadBtn.text = getString(R.string.simple_download_cta)
    }

    private fun showFriendlyError(error: FriendlyErrorMessage) {
        shimmerLayout.stopShimmer()
        loadingContainer.isVisible = false
        gridsContainer.isVisible = false
        errorContainer.isVisible = true
        errorTitleView.text = error.title
        errorSubtitleView.text = error.subtitle
        downloadBtn.isEnabled = false
        downloadBtn.text = getString(R.string.simple_download_cta)

        errorAuthSlot.removeAllViews()
        if (error.isAuthRequired) {
            val provider = SupportedAccountProvider.fromUrl(result.url)
            val signInButton = MaterialButton(requireContext()).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                text = getString(R.string.simple_error_sign_in_cta, provider.displayName)
                setOnClickListener {
                    accountSignInLauncher.launch(
                        AccountSignInActivity.createIntent(requireContext(), provider)
                    )
                }
            }
            errorAuthSlot.addView(signInButton)
            errorAuthSlot.isVisible = true

            lifecycleScope.launch {
                val alreadyConnected = withContext(Dispatchers.IO) {
                    AccountConnectionManager(requireContext()).isConnected(provider)
                }
                if (isAdded && alreadyConnected) {
                    signInButton.text = getString(
                        R.string.simple_error_refresh_signin_cta,
                        provider.displayName
                    )
                }
            }
        } else {
            errorAuthSlot.isVisible = false
        }
    }

    private fun startDownload() {
        val option = selectedOption ?: return
        downloadBtn.isEnabled = false

        lifecycleScope.launch {
            resultViewModel.cancelUpdateItemData()
            formatViewModel.cancelUpdateFormats()

            val queueResult = withContext(Dispatchers.IO) {
                val baseItem = downloadViewModel.createDownloadItemFromResult(
                    result = result,
                    givenType = option.type
                )
                val configuredItem = SimpleDownloadUiHelper.buildDownloadItem(baseItem, option)
                downloadViewModel.queueDownloads(listOf(configuredItem), ignoreDuplicates)
            }

            if (queueResult.message.isNotBlank()) {
                Toast.makeText(requireContext(), queueResult.message, Toast.LENGTH_LONG).show()
            } else if (queueResult.duplicateDownloadIDs.isEmpty()) {
                val toastText = if (option.type == DownloadType.audio) {
                    getString(R.string.simple_downloading_toast_audio, option.label)
                } else {
                    getString(R.string.simple_downloading_toast_video, option.label)
                }
                Toast.makeText(requireContext(), toastText, Toast.LENGTH_SHORT).show()
            }

            if (activity is ShareActivity && queueResult.duplicateDownloadIDs.isNotEmpty()) {
                // ShareActivity duplicate observer navigates to DownloadsAlreadyExistDialog
            } else {
                dismiss()
            }
        }
    }

    private fun openAdvancedOptions() {
        isHandingOffToAdvanced = true
        downloadCardViewModel.setResultItem(result)
        downloadCardViewModel.setDownloadItem(null)

        val targetType = selectedOption?.type ?: requestedType
        val bundle = bundleOf(
            "type" to targetType,
            "disableUpdateData" to result.title.isNotBlank(),
            "ignore_duplicates" to ignoreDuplicates
        )

        runCatching {
            findNavController().navigate(
                R.id.action_simpleDownloadBottomSheetDialog_to_downloadBottomSheetDialog,
                bundle
            )
        }.onFailure {
            isHandingOffToAdvanced = false
            dismiss()
        }
    }

    override fun onDismiss(dialog: DialogInterface) {
        if (!isHandingOffToAdvanced) {
            lifecycleScope.launch {
                resultViewModel.cancelUpdateItemData()
                formatViewModel.cancelUpdateFormats()
            }
        }
        super.onDismiss(dialog)
    }

    private fun dpToPx(dp: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp.toFloat(), resources.displayMetrics).toInt()
}
