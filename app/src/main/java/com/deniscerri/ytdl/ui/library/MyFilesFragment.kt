package com.deniscerri.ytdl.ui.library

import android.content.Context
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.core.net.toUri
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.documentfile.provider.DocumentFile
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.deniscerri.ytdl.R
import com.deniscerri.ytdl.database.DBManager
import com.deniscerri.ytdl.database.enums.DownloadType
import com.deniscerri.ytdl.database.models.HistoryItem
import com.deniscerri.ytdl.database.viewmodel.DownloadCardViewModel
import com.deniscerri.ytdl.database.viewmodel.HistoryViewModel
import com.deniscerri.ytdl.database.viewmodel.DownloadViewModel
import com.deniscerri.ytdl.ui.downloadcard.DownloadSheetRouter
import com.deniscerri.ytdl.ui.player.MediaPlayerActivity
import com.deniscerri.ytdl.util.FileUtil
import com.deniscerri.ytdl.util.simple.BidiTextHelper
import android.util.TypedValue
import com.deniscerri.ytdl.util.simple.LibraryFilterHelper
import com.deniscerri.ytdl.util.simple.LibrarySortHelper
import com.deniscerri.ytdl.util.simple.LibrarySortOrder
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.squareup.picasso.Picasso
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

/**
 * SnapTube-style organized media library ("My Files") backed by DownTube's existing History
 * database, with All / Videos / Music filters, inline search, 1-tap Media3 playback,
 * missing-file recovery, Share, Rename, and Delete actions.
 */
class MyFilesFragment : Fragment() {

    private lateinit var historyViewModel: HistoryViewModel
    private lateinit var downloadViewModel: DownloadViewModel
    private lateinit var downloadCardViewModel: DownloadCardViewModel

    private lateinit var adapter: MyFilesAdapter
    private lateinit var recyclerView: RecyclerView
    private lateinit var emptyState: View
    private lateinit var emptyTitle: TextView
    private lateinit var emptySubtitle: TextView
    private lateinit var exploreBtn: MaterialButton
    private lateinit var searchInput: EditText
    private lateinit var searchClearBtn: ImageButton
    private lateinit var chipGroup: ChipGroup
    private lateinit var summaryPill: TextView
    private lateinit var sortChip: Chip

    private var allItems: List<HistoryItem> = emptyList()
    private var currentTab: LibraryFilterHelper.FilterTab = LibraryFilterHelper.FilterTab.ALL
    private var currentQuery: String = ""
    private var currentSortOrder: LibrarySortOrder = LibrarySortOrder.NEWEST

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        historyViewModel = ViewModelProvider(requireActivity())[HistoryViewModel::class.java]
        downloadViewModel = ViewModelProvider(requireActivity())[DownloadViewModel::class.java]
        downloadCardViewModel = ViewModelProvider(requireActivity())[DownloadCardViewModel::class.java]
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_my_files, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val header = view.findViewById<View>(R.id.my_files_header)
        val baseTop = header.paddingTop
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            val top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            header.setPaddingRelative(header.paddingStart, baseTop + top, header.paddingEnd, header.paddingBottom)
            insets
        }

        recyclerView = view.findViewById(R.id.my_files_recycler)
        emptyState = view.findViewById(R.id.my_files_empty_state)
        emptyTitle = view.findViewById(R.id.my_files_empty_title)
        emptySubtitle = view.findViewById(R.id.my_files_empty_subtitle)
        exploreBtn = view.findViewById(R.id.my_files_explore_btn)
        searchInput = view.findViewById(R.id.my_files_search)
        searchClearBtn = view.findViewById(R.id.my_files_search_clear)
        chipGroup = view.findViewById(R.id.my_files_chip_group)
        summaryPill = view.findViewById(R.id.my_files_summary_pill)
        sortChip = view.findViewById(R.id.my_files_sort_chip)

        adapter = MyFilesAdapter(
            onItemClick = { item -> handlePlayItem(item) },
            onShareClick = { item ->
                val primaryPath = item.downloadPath.firstOrNull().orEmpty()
                if (primaryPath.isNotBlank()) {
                    FileUtil.shareFileIntent(requireContext(), item.downloadPath)
                }
            },
            onMoreClick = { anchor, item -> showOverflowMenu(anchor, item) }
        )

        sortChip.setOnClickListener { anchor -> showSortMenu(anchor) }
        recyclerView.layoutManager = LinearLayoutManager(requireContext())
        recyclerView.adapter = adapter

        exploreBtn.setOnClickListener {
            runCatching { findNavController().navigate(R.id.discoverFragment) }
        }

        searchClearBtn.setOnClickListener {
            searchInput.text.clear()
        }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                currentQuery = s?.toString().orEmpty()
                searchClearBtn.isVisible = currentQuery.isNotEmpty()
                applyFilters()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        chipGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            currentTab = when (checkedIds.firstOrNull()) {
                R.id.my_files_chip_videos -> LibraryFilterHelper.FilterTab.VIDEOS
                R.id.my_files_chip_music -> LibraryFilterHelper.FilterTab.MUSIC
                else -> LibraryFilterHelper.FilterTab.ALL
            }
            applyFilters()
        }

        observeHistory()
    }

    private fun observeHistory() {
        val dao = DBManager.getInstance(requireContext().applicationContext).historyDao
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                dao.getAllHistory().collectLatest { list ->
                    allItems = list.sortedByDescending { it.time }
                    applyFilters()
                }
            }
        }
    }

    private fun showSortMenu(anchor: View) {
        val popup = PopupMenu(requireContext(), anchor)
        popup.menu.add(0, 1, 0, R.string.my_files_sort_newest)
        popup.menu.add(0, 2, 1, R.string.my_files_sort_name)
        popup.menu.add(0, 3, 2, R.string.my_files_sort_size)
        popup.setOnMenuItemClickListener { menuItem ->
            currentSortOrder = when (menuItem.itemId) {
                2 -> LibrarySortOrder.NAME
                3 -> LibrarySortOrder.SIZE
                else -> LibrarySortOrder.NEWEST
            }
            sortChip.setText(
                when (currentSortOrder) {
                    LibrarySortOrder.NEWEST -> R.string.my_files_sort_newest
                    LibrarySortOrder.NAME -> R.string.my_files_sort_name
                    LibrarySortOrder.SIZE -> R.string.my_files_sort_size
                }
            )
            applyFilters()
            true
        }
        popup.show()
    }

    private fun applyFilters() {
        val filtered = LibraryFilterHelper.filter(allItems, currentTab, currentQuery)
        val sorted = LibrarySortHelper.sortItems(filtered, currentSortOrder)
        adapter.submitList(sorted)

        val summary = LibrarySortHelper.summarizeLibrary(sorted)
        if (summary.fileCount > 0) {
            summaryPill.text = resources.getQuantityString(
                R.plurals.my_files_count_summary,
                summary.fileCount,
                summary.fileCount,
                BidiTextHelper.isolateLtr(summary.formattedTotalSize)
            )
            summaryPill.isVisible = true
        } else {
            summaryPill.isVisible = false
        }

        val isEmpty = sorted.isEmpty()
        emptyState.isVisible = isEmpty
        recyclerView.isVisible = !isEmpty
        if (isEmpty) {
            val hasAnyDownloads = allItems.isNotEmpty()
            emptyTitle.setText(
                if (hasAnyDownloads) R.string.my_files_no_matches_title else R.string.my_files_empty_title
            )
            emptySubtitle.setText(
                if (hasAnyDownloads) R.string.my_files_no_matches_subtitle else R.string.my_files_empty_subtitle
            )
            exploreBtn.isVisible = !hasAnyDownloads
        }
    }

    private fun handlePlayItem(item: HistoryItem) {
        val primaryPath = item.downloadPath.firstOrNull().orEmpty()
        viewLifecycleOwner.lifecycleScope.launch {
            val exists = withContext(Dispatchers.IO) { doesMediaPathExist(requireContext(), primaryPath) }
            if (!isAdded) return@launch
            if (exists) {
                val category = LibraryFilterHelper.classify(item)
                val mediaType = if (category == LibraryFilterHelper.FilterTab.MUSIC) {
                    MediaPlayerActivity.MEDIA_TYPE_AUDIO
                } else {
                    MediaPlayerActivity.MEDIA_TYPE_VIDEO
                }
                startActivity(
                    MediaPlayerActivity.createIntent(
                        context = requireContext(),
                        filePath = primaryPath,
                        title = item.title,
                        author = item.author,
                        thumbUrl = item.thumb,
                        mediaType = mediaType
                    )
                )
            } else {
                showMissingFileDialog(item)
            }
        }
    }

    private fun showMissingFileDialog(item: HistoryItem) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.my_files_missing_title)
            .setMessage(R.string.my_files_missing_message)
            .setNegativeButton(R.string.my_files_remove_from_list) { _, _ ->
                historyViewModel.delete(item, deleteFile = false)
            }
            .setPositiveButton(R.string.my_files_redownload) { _, _ ->
                triggerRedownload(item)
            }
            .show()
    }

    private fun triggerRedownload(item: HistoryItem) {
        if (item.url.isBlank()) return
        val resultItem = downloadViewModel.createEmptyResultItem(item.url).copy(
            title = item.title,
            author = item.author,
            thumb = item.thumb,
            duration = item.duration
        )
        downloadCardViewModel.setResultItem(resultItem)
        downloadCardViewModel.setDownloadItem(null)
        val prefs = PreferenceManager.getDefaultSharedPreferences(requireContext())
        val destId = DownloadSheetRouter.destinationId(
            prefs = prefs,
            resultItem = resultItem,
            type = item.type,
            isPlaylistOrBatch = false
        )
        runCatching {
            findNavController().navigate(destId, bundleOf("type" to item.type))
        }
    }

    private fun showOverflowMenu(anchor: View, item: HistoryItem) {
        val popup = PopupMenu(requireContext(), anchor)
        popup.menu.add(0, 1, 0, R.string.my_files_action_play)
        popup.menu.add(0, 2, 1, R.string.share)
        popup.menu.add(0, 3, 2, R.string.my_files_open_external)
        popup.menu.add(0, 4, 3, R.string.my_files_action_rename)
        popup.menu.add(0, 5, 4, R.string.my_files_action_delete)

        popup.setOnMenuItemClickListener { menuItem ->
            val primaryPath = item.downloadPath.firstOrNull().orEmpty()
            when (menuItem.itemId) {
                1 -> handlePlayItem(item)
                2 -> {
                    if (primaryPath.isNotBlank()) {
                        FileUtil.shareFileIntent(requireContext(), item.downloadPath)
                    }
                }
                3 -> {
                    if (primaryPath.isNotBlank()) {
                        FileUtil.openFileIntent(requireContext(), primaryPath)
                    }
                }
                4 -> showRenameDialog(item)
                5 -> showDeleteDialog(item)
            }
            true
        }
        popup.show()
    }

    private fun showRenameDialog(item: HistoryItem) {
        val primaryPath = item.downloadPath.firstOrNull().orEmpty()
        if (primaryPath.isBlank() || primaryPath.startsWith("content://")) {
            Toast.makeText(requireContext(), R.string.my_files_rename_unsupported, Toast.LENGTH_SHORT).show()
            return
        }
        val currentFile = File(primaryPath)
        if (!currentFile.exists()) {
            showMissingFileDialog(item)
            return
        }

        val input = EditText(requireContext()).apply {
            setText(currentFile.nameWithoutExtension)
            setSelection(text.length)
        }
        val container = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.my_files_action_rename)
            .setView(container)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.ok) { _, _ ->
                val newBaseName = input.text.toString().trim()
                    .replace(Regex("[/\\\\:*?\"<>|]"), "_")
                if (newBaseName.isBlank()) return@setPositiveButton
                val ext = currentFile.extension
                val newName = if (ext.isNotBlank()) "$newBaseName.$ext" else newBaseName
                val targetFile = File(currentFile.parentFile, newName)
                viewLifecycleOwner.lifecycleScope.launch {
                    val renamed = withContext(Dispatchers.IO) {
                        !targetFile.exists() && currentFile.renameTo(targetFile)
                    }
                    if (!isAdded) return@launch
                    if (renamed) {
                        val updatedPaths = item.downloadPath.toMutableList().apply {
                            this[0] = targetFile.absolutePath
                        }
                        historyViewModel.update(
                            item.copy(
                                title = newBaseName,
                                downloadPath = updatedPaths
                            )
                        )
                    } else {
                        Toast.makeText(requireContext(), R.string.my_files_rename_failed, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .show()
    }

    private fun showDeleteDialog(item: HistoryItem) {
        val checkBox = CheckBox(requireContext()).apply {
            setText(R.string.my_files_delete_from_device)
            isChecked = false
        }
        val container = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(checkBox)
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.my_files_delete_title)
            .setMessage(item.title.ifBlank { item.url })
            .setView(container)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.my_files_action_delete) { _, _ ->
                historyViewModel.delete(item, deleteFile = checkBox.isChecked)
            }
            .show()
    }

    private fun doesMediaPathExist(context: Context, path: String): Boolean {
        if (path.isBlank()) return false
        return if (path.startsWith("content://")) {
            runCatching { DocumentFile.fromSingleUri(context, path.toUri())?.exists() == true }.getOrDefault(false)
        } else {
            File(path).exists()
        }
    }

    private class MyFilesAdapter(
        private val onItemClick: (HistoryItem) -> Unit,
        private val onShareClick: (HistoryItem) -> Unit,
        private val onMoreClick: (View, HistoryItem) -> Unit
    ) : ListAdapter<HistoryItem, MyFilesAdapter.ViewHolder>(DIFF_CALLBACK) {

        private val dateFormat = DateFormat.getDateInstance(DateFormat.MEDIUM)

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val thumbCard: MaterialCardView = view.findViewById(R.id.my_file_thumb_card)
            val thumb: ImageView = view.findViewById(R.id.my_file_thumb)
            val playOverlay: View = view.findViewById(R.id.my_file_play_overlay)
            val durationPill: TextView = view.findViewById(R.id.my_file_duration_pill)
            val title: TextView = view.findViewById(R.id.my_file_title)
            val author: TextView = view.findViewById(R.id.my_file_author)
            val meta: TextView = view.findViewById(R.id.my_file_meta)
            val shareBtn: ImageButton = view.findViewById(R.id.my_file_share_btn)
            val moreBtn: ImageButton = view.findViewById(R.id.my_file_more_btn)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_my_file_card, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = getItem(position)
            val category = LibraryFilterHelper.classify(item)
            val isMusic = category == LibraryFilterHelper.FilterTab.MUSIC
            val dm = holder.itemView.resources.displayMetrics

            val targetW = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, if (isMusic) 60f else 96f, dm).toInt()
            val targetH = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, if (isMusic) 60f else 54f, dm).toInt()
            if (holder.thumbCard.layoutParams.width != targetW || holder.thumbCard.layoutParams.height != targetH) {
                holder.thumbCard.layoutParams = holder.thumbCard.layoutParams.apply {
                    width = targetW
                    height = targetH
                }
            }

            holder.playOverlay.isVisible = !isMusic
            val cleanDuration = item.duration.trim().takeIf { it.isNotBlank() && it != "-1" && it != "0" }
            holder.durationPill.text = cleanDuration.orEmpty()
            holder.durationPill.isVisible = !isMusic && cleanDuration != null

            holder.title.text = item.title.ifBlank { item.url }
            holder.author.text = item.author
            holder.author.isVisible = item.author.isNotBlank()

            val metaParts = mutableListOf<String>()
            val sizeBytes = item.filesize.takeIf { it > 0L } ?: run {
                val p = item.downloadPath.firstOrNull().orEmpty()
                if (p.isNotBlank() && !p.startsWith("content://")) File(p).takeIf { it.exists() }?.length() ?: 0L else 0L
            }
            if (sizeBytes > 0L) {
                val formatted = FileUtil.convertFileSize(sizeBytes)
                if (formatted != "?") metaParts.add(formatted)
            }
            if (item.time > 0L) {
                val millis = if (item.time < 10_000_000_000L) item.time * 1000L else item.time
                metaParts.add(dateFormat.format(Date(millis)))
            }
            holder.meta.text = metaParts.joinToString(" • ")

            val placeholder = if (isMusic) R.drawable.ic_music else R.drawable.ic_video
            if (item.thumb.isNotBlank()) {
                Picasso.get()
                    .load(item.thumb)
                    .placeholder(placeholder)
                    .error(placeholder)
                    .fit()
                    .centerCrop()
                    .into(holder.thumb)
            } else {
                holder.thumb.setImageResource(placeholder)
            }

            holder.itemView.setOnClickListener { onItemClick(item) }
            holder.shareBtn.setOnClickListener { onShareClick(item) }
            holder.moreBtn.setOnClickListener { onMoreClick(it, item) }
        }

        companion object {
            private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<HistoryItem>() {
                override fun areItemsTheSame(oldItem: HistoryItem, newItem: HistoryItem): Boolean =
                    oldItem.id == newItem.id

                override fun areContentsTheSame(oldItem: HistoryItem, newItem: HistoryItem): Boolean =
                    oldItem == newItem
            }
        }
    }
}
