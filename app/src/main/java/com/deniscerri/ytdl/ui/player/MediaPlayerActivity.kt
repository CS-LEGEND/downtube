package com.deniscerri.ytdl.ui.player

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.deniscerri.ytdl.R
import com.deniscerri.ytdl.util.FileUtil
import com.deniscerri.ytdl.util.ThemeUtil
import com.google.android.material.chip.Chip
import com.squareup.picasso.Picasso
import java.io.File

/**
 * In-app AndroidX Media3 (ExoPlayer) media player supporting local videos and audio files,
 * variable playback speed, Picture-in-Picture (Android 8+), Share, and External App handoff.
 */
class MediaPlayerActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_FILE_PATH = "extra_file_path"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_AUTHOR = "extra_author"
        const val EXTRA_THUMB = "extra_thumb"
        const val EXTRA_MEDIA_TYPE = "extra_media_type"

        const val MEDIA_TYPE_VIDEO = "VIDEO"
        const val MEDIA_TYPE_AUDIO = "AUDIO"

        private val PLAYBACK_SPEEDS = floatArrayOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

        fun createIntent(
            context: Context,
            filePath: String,
            title: String,
            author: String,
            thumbUrl: String,
            mediaType: String
        ): Intent = Intent(context, MediaPlayerActivity::class.java).apply {
            putExtra(EXTRA_FILE_PATH, filePath)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_AUTHOR, author)
            putExtra(EXTRA_THUMB, thumbUrl)
            putExtra(EXTRA_MEDIA_TYPE, mediaType)
        }
    }

    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var topBar: View
    private lateinit var audioOverlay: View
    private lateinit var speedChip: Chip

    private var filePath: String = ""
    private var mediaTitle: String = ""
    private var mediaAuthor: String = ""
    private var thumbUrl: String = ""
    private var isAudioMode: Boolean = false
    private var speedIndex: Int = 1 // 1.0x

    @OptIn(UnstableApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_media_player)
        ThemeUtil.applySystemBars(this, forceDarkScreen = true)

        filePath = intent.getStringExtra(EXTRA_FILE_PATH).orEmpty()
        mediaTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        mediaAuthor = intent.getStringExtra(EXTRA_AUTHOR).orEmpty()
        thumbUrl = intent.getStringExtra(EXTRA_THUMB).orEmpty()
        isAudioMode = intent.getStringExtra(EXTRA_MEDIA_TYPE) == MEDIA_TYPE_AUDIO

        if (filePath.isBlank()) {
            finish()
            return
        }

        playerView = findViewById(R.id.media_player_view)
        topBar = findViewById(R.id.media_top_bar)
        audioOverlay = findViewById(R.id.media_audio_overlay)
        speedChip = findViewById(R.id.media_speed_chip)

        applyTopInsets()
        bindHeader()
        configureAudioOverlay()
        initializePlayer()
    }

    private fun applyTopInsets() {
        val baseTop = topBar.paddingTop
        ViewCompat.setOnApplyWindowInsetsListener(topBar) { v, insets ->
            val top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            v.setPadding(v.paddingLeft, baseTop + top, v.paddingRight, v.paddingBottom)
            insets
        }
    }

    private fun bindHeader() {
        findViewById<TextView>(R.id.media_title).text = mediaTitle.ifBlank {
            File(filePath).name
        }
        findViewById<ImageButton>(R.id.media_back_btn).setOnClickListener {
            finish()
        }
        speedChip.setOnClickListener {
            speedIndex = (speedIndex + 1) % PLAYBACK_SPEEDS.size
            val speed = PLAYBACK_SPEEDS[speedIndex]
            player?.playbackParameters = PlaybackParameters(speed)
            speedChip.text = formatSpeedLabel(speed)
        }
        findViewById<ImageButton>(R.id.media_share_btn).setOnClickListener {
            FileUtil.shareFileIntent(this, listOf(filePath))
        }
        findViewById<ImageButton>(R.id.media_external_btn).setOnClickListener {
            player?.pause()
            FileUtil.openFileIntent(this, filePath)
        }
    }

    private fun configureAudioOverlay() {
        audioOverlay.isVisible = isAudioMode
        if (!isAudioMode) return

        findViewById<TextView>(R.id.media_audio_title).text = mediaTitle.ifBlank { File(filePath).name }
        val authorView = findViewById<TextView>(R.id.media_audio_author)
        authorView.text = mediaAuthor
        authorView.isVisible = mediaAuthor.isNotBlank()

        val coverView = findViewById<ImageView>(R.id.media_audio_cover)
        if (thumbUrl.isNotBlank()) {
            Picasso.get()
                .load(thumbUrl)
                .placeholder(R.drawable.ic_music)
                .error(R.drawable.ic_music)
                .into(coverView)
        } else {
            coverView.setImageResource(R.drawable.ic_music)
        }
    }

    @OptIn(UnstableApi::class)
    private fun initializePlayer() {
        val mediaUri: Uri = if (filePath.startsWith("content://") || filePath.startsWith("file://")) {
            filePath.toUri()
        } else {
            Uri.fromFile(File(filePath))
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(if (isAudioMode) C.AUDIO_CONTENT_TYPE_MUSIC else C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val exoPlayer = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus= */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        player = exoPlayer
        playerView.player = exoPlayer

        if (isAudioMode) {
            playerView.controllerShowTimeoutMs = 0
            playerView.controllerHideOnTouch = false
            playerView.showController()
        } else {
            playerView.setControllerVisibilityListener(
                PlayerView.ControllerVisibilityListener { visibility ->
                    if (!isInPictureInPictureModeCompat()) {
                        topBar.isVisible = visibility == View.VISIBLE
                    }
                }
            )
        }

        exoPlayer.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                Toast.makeText(
                    this@MediaPlayerActivity,
                    R.string.media_player_playback_error,
                    Toast.LENGTH_SHORT
                ).show()
            }
        })

        exoPlayer.setMediaItem(MediaItem.fromUri(mediaUri))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !isAudioMode && player?.isPlaying == true) {
            val aspect = Rational(16, 9)
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(aspect)
                .build()
            runCatching { enterPictureInPictureMode(params) }
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        topBar.isVisible = !isInPictureInPictureMode
        playerView.useController = !isInPictureInPictureMode
    }

    override fun onStop() {
        super.onStop()
        if (!isInPictureInPictureModeCompat()) {
            player?.pause()
        }
    }

    override fun onDestroy() {
        playerView.player = null
        player?.release()
        player = null
        super.onDestroy()
    }

    private fun isInPictureInPictureModeCompat(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode

    private fun formatSpeedLabel(speed: Float): String =
        if (speed % 1.0f == 0f) "${speed.toInt()}x" else "${speed}x"
}
