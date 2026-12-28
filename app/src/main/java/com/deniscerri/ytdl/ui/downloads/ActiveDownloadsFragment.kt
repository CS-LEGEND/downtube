package com.deniscerri.ytdl.ui.downloads

import android.annotation.SuppressLint
import android.app.Activity
import android.content.SharedPreferences
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.RelativeLayout
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.work.WorkManager
import com.deniscerri.ytdl.R
import com.deniscerri.ytdl.database.models.DownloadItem
import com.deniscerri.ytdl.database.viewmodel.DownloadViewModel
import com.deniscerri.ytdl.ui.adapter.ActiveDownloadAdapter
import com.deniscerri.ytdl.ui.downloadcard.DownloadSheetRouter
import com.deniscerri.ytdl.util.Extensions.forceFastScrollMode
import com.deniscerri.ytdl.util.NotificationUtil
import com.deniscerri.ytdl.util.WorkerEventBus
import com.deniscerri.ytdl.util.simple.DownloadCardMetricsFormatter
import com.google.android.material.badge.ExperimentalBadgeUtils
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.LinearProgressIndicator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ActiveDownloadsFragment : Fragment(), ActiveDownloadAdapter.OnItemClickListener {
    private var fragmentView: View? = null
    private var activity: Activity? = null
    private lateinit var downloadViewModel: DownloadViewModel

    private lateinit var activeRecyclerView: RecyclerView
    private lateinit var activeDownloads: ActiveDownloadAdapter

    private lateinit var notificationUtil: NotificationUtil
    private lateinit var noResults: RelativeLayout
    private var simpleEmptyState: View? = null
    private lateinit var workManager: WorkManager
    private lateinit var preferences: SharedPreferences

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        fragmentView = inflater.inflate(R.layout.fragment_active, container, false)
        return fragmentView
    }

    @OptIn(ExperimentalBadgeUtils::class)
    @SuppressLint("NotifyDataSetChanged", "RestrictedApi")
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        activity = getActivity()
        notificationUtil = NotificationUtil(requireContext())
        downloadViewModel = ViewModelProvider(this)[DownloadViewModel::class.java]
        workManager = WorkManager.getInstance(requireContext())
        preferences = PreferenceManager.getDefaultSharedPreferences(requireContext())

        activeDownloads = ActiveDownloadAdapter(this, requireActivity())
        activeRecyclerView = view.findViewById(R.id.download_recyclerview)
        activeRecyclerView.forceFastScrollMode()
        activeRecyclerView.adapter = activeDownloads
        activeRecyclerView.layoutManager = GridLayoutManager(context, resources.getInteger(R.integer.grid_size))

        noResults = view.findViewById(R.id.no_results)
        simpleEmptyState = view.findViewById(R.id.simple_downloads_empty)
        view.findViewById<MaterialButton>(R.id.simple_downloads_explore_btn)?.setOnClickListener {
            val bottomNav = requireActivity().findViewById<BottomNavigationView?>(R.id.bottomNavigationView)
            if (bottomNav != null && bottomNav.menu.findItem(R.id.discoverFragment) != null) {
                bottomNav.selectedItemId = R.id.discoverFragment
            } else {
                runCatching { findNavController().navigate(R.id.discoverFragment) }
            }
        }

        downloadViewModel.pausedAllDownloads.observe(viewLifecycleOwner) { value ->
            if (value == DownloadViewModel.PausedAllDownloadsState.PAUSE || value == DownloadViewModel.PausedAllDownloadsState.RESUME) {
                activeDownloads.notifyDataSetChanged()
            }
        }

        lifecycleScope.launch {
            downloadViewModel.activePausedDownloads.collectLatest { items ->
                val isSimple = DownloadSheetRouter.isSimpleModeEnabled(preferences)
                val empty = items.isEmpty()
                simpleEmptyState?.isVisible = empty && isSimple
                noResults.isVisible = empty && !isSimple
                activeDownloads.submitList(items)
                activeRecyclerView.scrollTo(0, 0)

                if (empty) {
                    requireActivity().window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    requireActivity().window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                WorkerEventBus.events.collectLatest { event ->
                    val root = view
                    val progressBar = root.findViewWithTag<LinearProgressIndicator>("${event.downloadItemID}##progress")
                    val outputText = root.findViewWithTag<TextView>("${event.downloadItemID}##output")
                    val stagePill = root.findViewWithTag<TextView>("${event.downloadItemID}##stage")

                    requireActivity().runOnUiThread {
                        try {
                            if (progressBar != null) {
                                if (event.progress > 0) {
                                    progressBar.isIndeterminate = false
                                    progressBar.setProgressCompat(event.progress, true)
                                }
                            }
                            if (DownloadSheetRouter.isSimpleModeEnabled(preferences)) {
                                val summary = DownloadCardMetricsFormatter.parseProgressLine(
                                    rawLine = event.output,
                                    progressPercent = event.progress,
                                    isPaused = false
                                )
                                if (stagePill != null) {
                                    ActiveDownloadAdapter.applyStagePill(requireContext(), stagePill, summary.stage)
                                }
                                if (outputText != null) {
                                    outputText.text = summary.compactLine
                                    outputText.isVisible = summary.compactLine.isNotBlank()
                                }
                            } else {
                                outputText?.text = event.output
                            }
                        } catch (ignored: Exception) {
                        }
                    }
                }
            }
        }
    }

    override fun onCancelClick(itemID: Long) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                downloadViewModel.cancelDownload(itemID)
            }
        }
    }

    override fun onOutputClick(item: DownloadItem) {
        if (item.logID != null && item.logID != 0L) {
            val bundle = Bundle()
            bundle.putLong("logID", item.logID!!)
            findNavController().navigate(R.id.downloadLogFragment, bundle)
        }
    }

    override fun onPauseClick(itemID: Long) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                downloadViewModel.pauseDownload(itemID)
            }
        }
    }

    override fun onResumeClick(itemID: Long) {
        downloadViewModel.resumeDownload(itemID)
    }
}