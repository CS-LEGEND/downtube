package com.deniscerri.ytdl.ui.adapter

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.AsyncDifferConfig
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.deniscerri.ytdl.R
import com.deniscerri.ytdl.database.models.DownloadItem
import com.deniscerri.ytdl.database.repository.DownloadRepository
import com.deniscerri.ytdl.ui.downloadcard.DownloadSheetRouter
import com.deniscerri.ytdl.util.Extensions.loadBlurryThumbnail
import com.deniscerri.ytdl.util.FileUtil
import com.deniscerri.ytdl.util.WorkerEventBus
import com.deniscerri.ytdl.util.simple.DownloadCardMetricsFormatter
import com.deniscerri.ytdl.util.simple.DownloadStage
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.progressindicator.LinearProgressIndicator

class ActiveDownloadAdapter(
    private val onItemClickListener: OnItemClickListener,
    private val activity: Activity
) : ListAdapter<DownloadItem?, ActiveDownloadAdapter.ViewHolder>(
    AsyncDifferConfig.Builder(DIFF_CALLBACK).build()
) {
    private val sharedPreferences: SharedPreferences =
        PreferenceManager.getDefaultSharedPreferences(activity)

    class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val cardView: MaterialCardView = itemView.findViewById(R.id.active_download_card_view)
    }

    override fun getItemViewType(position: Int): Int {
        return if (DownloadSheetRouter.isSimpleModeEnabled(sharedPreferences)) {
            VIEW_TYPE_SIMPLE
        } else {
            VIEW_TYPE_PRO
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val layoutRes = if (viewType == VIEW_TYPE_SIMPLE) {
            R.layout.simple_active_download_card
        } else {
            R.layout.active_download_card
        }
        val cardView = LayoutInflater.from(parent.context).inflate(layoutRes, parent, false)
        return ViewHolder(cardView)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = getItem(position) ?: return
        val card = holder.cardView
        card.tag = "${item.id}##card"
        val uiHandler = Handler(Looper.getMainLooper())
        val thumbnail = card.findViewById<ImageView>(R.id.image_view)

        val hideThumb = sharedPreferences.getStringSet("hide_thumbnails", emptySet())!!.contains("queue")
        uiHandler.post { thumbnail.loadBlurryThumbnail(activity, hideThumb, item.thumb) }

        val progressBar = card.findViewById<LinearProgressIndicator>(R.id.progress)
        progressBar.tag = "${item.id}##progress"

        val itemTitle = card.findViewById<TextView>(R.id.title)
        val rawTitle = item.title.ifEmpty { item.playlistTitle.ifEmpty { item.url } }
        itemTitle.text = if (holder.itemViewType == VIEW_TYPE_PRO && rawTitle.length > 100) {
            rawTitle.substring(0, 40) + "..."
        } else {
            rawTitle
        }

        val output = card.findViewById<TextView>(R.id.output)
        output.tag = "${item.id}##output"

        val latest = WorkerEventBus.latest.value[item.id]
        val latestProgress = latest?.progress ?: 0
        val isPaused = item.status == DownloadRepository.Status.Paused.toString()

        val stagePill = card.findViewById<TextView?>(R.id.simple_stage_pill)
        if (stagePill != null) {
            stagePill.tag = "${item.id}##stage"
            val summary = DownloadCardMetricsFormatter.parseProgressLine(
                rawLine = latest?.output,
                progressPercent = latestProgress,
                isPaused = isPaused
            )
            applyStagePill(activity, stagePill, summary.stage)
            output.text = summary.compactLine
            output.isVisible = summary.compactLine.isNotBlank()
            progressBar.progress = if (isPaused) (summary.percent ?: 0) else latestProgress
        } else {
            // Pro Mode legacy card fields
            val author = card.findViewById<TextView>(R.id.author)
            var info = item.author
            if (item.duration.isNotEmpty() && item.duration != "-1") {
                if (item.author.isNotEmpty()) info += " • "
                info += item.duration
            }
            author.text = info

            val type = card.findViewById<MaterialButton>(R.id.download_type)
            type.setIconResource(item.type.icon)

            val formatDetailsChip = card.findViewById<Chip>(R.id.format_note)
            val sideDetails = mutableListOf<String>()
            sideDetails.add(item.format.format_note.uppercase().replace("\n", " "))
            sideDetails.add(item.container.uppercase().ifEmpty { item.format.container.uppercase() })
            val fileSize = FileUtil.convertFileSize(item.format.filesize)
            if (fileSize != "?" && item.downloadSections.isBlank()) sideDetails.add(fileSize)
            formatDetailsChip.text = sideDetails.filter { it.isNotBlank() }.joinToString("  ·  ")
            formatDetailsChip.isVisible = formatDetailsChip.text.isNotBlank()

            progressBar.progress = if (isPaused) 0 else latestProgress
            output.text = if (isPaused) activity.getString(R.string.exo_download_paused) else (latest?.output ?: "")
        }

        output.setOnClickListener { onItemClickListener.onOutputClick(item) }

        val cancelButton = card.findViewById<MaterialButton>(R.id.active_download_delete)
        cancelButton.setOnClickListener { onItemClickListener.onCancelClick(item.id) }
        cancelButton.isEnabled = true

        val resumeButton = card.findViewById<MaterialButton>(R.id.active_download_resume)
        resumeButton.isEnabled = true
        if (isPaused) {
            resumeButton.setIconResource(R.drawable.exomedia_ic_play_arrow_white)
            resumeButton.contentDescription = activity.getString(R.string.download_action_resume)
            resumeButton.setOnClickListener {
                resumeButton.isEnabled = false
                onItemClickListener.onResumeClick(item.id)
            }
            progressBar.isIndeterminate = false
        } else {
            resumeButton.setIconResource(R.drawable.exomedia_ic_pause_white)
            resumeButton.contentDescription = activity.getString(R.string.download_action_pause)
            resumeButton.setOnClickListener {
                resumeButton.isEnabled = false
                onItemClickListener.onPauseClick(item.id)
            }
            progressBar.isIndeterminate = progressBar.progress <= 0
        }
    }

    interface OnItemClickListener {
        fun onCancelClick(itemID: Long)
        fun onOutputClick(item: DownloadItem)
        fun onPauseClick(itemID: Long)
        fun onResumeClick(itemID: Long)
    }

    companion object {
        private const val VIEW_TYPE_PRO = 0
        private const val VIEW_TYPE_SIMPLE = 1

        fun applyStagePill(context: Context, pill: TextView, stage: DownloadStage) {
            val (textRes, bgRes, fgRes) = when (stage) {
                DownloadStage.PREPARING -> Triple(
                    R.string.download_stage_preparing,
                    R.color.downtube_stage_preparing_bg,
                    R.color.downtube_stage_preparing_fg
                )
                DownloadStage.DOWNLOADING -> Triple(
                    R.string.download_stage_downloading,
                    R.color.downtube_stage_downloading_bg,
                    R.color.downtube_stage_downloading_fg
                )
                DownloadStage.SAVING -> Triple(
                    R.string.download_stage_saving,
                    R.color.downtube_stage_saving_bg,
                    R.color.downtube_stage_saving_fg
                )
                DownloadStage.PAUSED -> Triple(
                    R.string.download_stage_paused,
                    R.color.downtube_status_disconnected_bg,
                    R.color.downtube_status_disconnected_fg
                )
            }
            pill.setText(textRes)
            pill.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(context, bgRes))
            pill.setTextColor(ContextCompat.getColor(context, fgRes))
        }

        private val DIFF_CALLBACK: DiffUtil.ItemCallback<DownloadItem> = object : DiffUtil.ItemCallback<DownloadItem>() {
            override fun areItemsTheSame(oldItem: DownloadItem, newItem: DownloadItem): Boolean =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: DownloadItem, newItem: DownloadItem): Boolean =
                oldItem.id == newItem.id &&
                    oldItem.title == newItem.title &&
                    oldItem.author == newItem.author &&
                    oldItem.thumb == newItem.thumb &&
                    oldItem.status == newItem.status
        }
    }
}